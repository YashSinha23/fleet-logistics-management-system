package com.logisticfleet.fleetassignmentservice.assignment;

import com.logisticfleet.fleetassignmentservice.catalog.FleetCatalogRepository;
import com.logisticfleet.fleetassignmentservice.driver.DriverRankingService;
import com.logisticfleet.fleetassignmentservice.driver.DriverStateRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.datasource.hikari.maximum-pool-size=10",
        "spring.datasource.hikari.connection-timeout=15000",
        "spring.datasource.hikari.connection-init-sql=SET statement_timeout = '15s'"
})
@ActiveProfiles("test")
@Execution(ExecutionMode.SAME_THREAD)
class AssignmentConcurrencyTests {

    private static final int REQUESTS = 100;
    private static final double LATITUDE = 35.6762;
    private static final double LONGITUDE = 139.6503;

    @Autowired private AssignmentService service;
    @Autowired private AssignmentRepository assignments;
    @Autowired private FleetCatalogRepository catalog;
    @Autowired private DriverStateRepository state;
    @Autowired private DriverRankingService ranking;
    @Autowired private JdbcClient jdbc;
    @Autowired private TransactionTemplate transactions;

    private final List<UUID> drivers = new ArrayList<>();
    private final List<UUID> orders = new ArrayList<>();

    @BeforeEach
    void checkTestArea() {
        assertTrue(ranking.rankDrivers(LATITUDE, LONGITUDE, OffsetDateTime.now(ZoneOffset.UTC)).isEmpty(),
                "An existing driver is eligible near the test pickup");
    }

    // Workers use separate transactions, so fixtures must commit before the race.
    private UUID createDriver(double offset) {
        UUID id = UUID.randomUUID();
        drivers.add(id);
        transactions.executeWithoutResult(status -> {
            assertEquals(1, catalog.insertDriver(id, "Concurrency Test Driver", true));
            assertTrue(state.recordLocation(id, LATITUDE + offset, LONGITUDE, OffsetDateTime.now(ZoneOffset.UTC)));
            state.setAvailable(id, true);
        });
        return id;
    }

    private UUID newOrder() {
        UUID id = UUID.randomUUID();
        orders.add(id);
        return id;
    }

    @AfterEach
    void removeFixtures() {
        transactions.executeWithoutResult(status -> {
            if (!orders.isEmpty() && !drivers.isEmpty()) {
                jdbc.sql("DELETE FROM assignments WHERE order_id IN (:orders) AND driver_id IN (:drivers)")
                        .param("orders", orders).param("drivers", drivers).update();
            }
            if (!drivers.isEmpty()) {
                jdbc.sql("DELETE FROM driver_locations WHERE driver_id IN (:drivers)")
                        .param("drivers", drivers).update();
                jdbc.sql("DELETE FROM drivers WHERE id IN (:drivers)")
                        .param("drivers", drivers).update();
            }
        });
    }

    @Test
    void oneDriverHasOneWinnerAcrossHundredDistinctOrders() throws Exception {
        UUID driver = createDriver(0.001);
        List<UUID> requests = IntStream.range(0, REQUESTS).mapToObj(i -> newOrder()).toList();
        var results = race(requests);
        var winners = results.stream().flatMap(Optional::stream).toList();

        assertEquals(1, winners.size());
        assertEquals(99, results.stream().filter(Optional::isEmpty).count());
        Assignment winner = winners.getFirst();
        assertTrue(requests.contains(winner.orderId()));
        assertEquals(driver, winner.driverId());
        checkSingleCommittedAssignment(winner);
    }

    @Test
    void hundredRetriesShareOneAssignment() throws Exception {
        UUID driver = createDriver(0.001);
        UUID order = newOrder();
        var results = race(Collections.nCopies(REQUESTS, order));
        Assignment first = results.getFirst().orElseThrow();

        assertEquals(order, first.orderId());
        assertEquals(driver, first.driverId());
        for (var result : results) {
            assertEquals(first, result.orElseThrow());
        }
        checkSingleCommittedAssignment(first);
    }

    @Test
    void skipsLockedClosestDriverBeforeLockIsReleased() {
        UUID closest = createDriver(0.001);
        UUID second = createDriver(0.010);
        UUID order = newOrder();
        assertEquals(closest, ranking.rankDrivers(LATITUDE, LONGITUDE,
                OffsetDateTime.now(ZoneOffset.UTC)).getFirst().driverId());

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            transactions.executeWithoutResult(status -> {
                assertTrue(assignments.lockAvailableDriver(closest).isPresent());
                var request = executor.submit(() -> service.assignDriver(order, LATITUDE, LONGITUDE));
                // Await completion while the closest driver is still locked.
                var result = assertDoesNotThrow(() -> request.get(10, TimeUnit.SECONDS));
                assertEquals(second, result.orElseThrow().driverId());
            });
        }
        assertTrue(isAvailable(closest));
        checkSingleCommittedAssignment(assignments.findActiveByOrderId(order).orElseThrow());
    }

    private List<Optional<Assignment>> race(List<UUID> requests) throws Exception {
        var ready = new CountDownLatch(REQUESTS);
        var start = new CountDownLatch(1);
        List<Future<Optional<Assignment>>> futures = new ArrayList<>();
        List<Optional<Assignment>> results = new ArrayList<>();

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                for (UUID order : requests) {
                    futures.add(executor.submit(() -> {
                        ready.countDown();
                        assertTrue(start.await(30, TimeUnit.SECONDS), "Start signal timed out");
                        return service.assignDriver(order, LATITUDE, LONGITUDE);
                    }));
                }
                assertTrue(ready.await(20, TimeUnit.SECONDS), "Workers failed to reach the start");
                start.countDown();
                for (var future : futures) {
                    results.add(future.get(45, TimeUnit.SECONDS));
                }
            } finally {
                start.countDown();
                futures.forEach(future -> future.cancel(true));
            }
        }
        assertEquals(REQUESTS, results.size());
        return results;
    }

    private void checkSingleCommittedAssignment(Assignment expected) {
        assertEquals("ACTIVE", expected.status());
        assertEquals(expected, assignments.findActiveByOrderId(expected.orderId()).orElseThrow());
        assertFalse(isAvailable(expected.driverId()));
        long count = jdbc.sql("""
                SELECT COUNT(*) FROM assignments
                WHERE driver_id IN (:drivers) OR order_id IN (:orders)
                """)
                .param("drivers", drivers).param("orders", orders).query(Long.class).single();
        assertEquals(1L, count);
    }

    private boolean isAvailable(UUID driver) {
        return jdbc.sql("SELECT available FROM drivers WHERE id = :id")
                .param("id", driver).query(Boolean.class).single();
    }
}
