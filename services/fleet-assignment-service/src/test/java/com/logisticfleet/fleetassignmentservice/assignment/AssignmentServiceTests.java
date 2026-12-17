package com.logisticfleet.fleetassignmentservice.assignment;

import com.logisticfleet.fleetassignmentservice.catalog.FleetCatalogRepository;
import com.logisticfleet.fleetassignmentservice.driver.DriverStateRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
class AssignmentServiceTests {

    private static final double PICKUP_LATITUDE = -33.8688;
    private static final double PICKUP_LONGITUDE = 151.2093;

    @Autowired
    private AssignmentService assignmentService;

    @Autowired
    private FleetCatalogRepository catalog;

    @Autowired
    private DriverStateRepository driverState;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void assignsClosestAvailableDriver() {
        UUID closest = createDriver(0.001);
        UUID farther = createDriver(0.015);

        UUID orderId = UUID.randomUUID();

        Assignment assignment = assignmentService.assignDriver(
                orderId,
                PICKUP_LATITUDE,
                PICKUP_LONGITUDE
        ).orElseThrow();

        assertEquals(orderId, assignment.orderId());
        assertEquals(closest, assignment.driverId());
        assertEquals("ACTIVE", assignment.status());

        assertFalse(isAvailable(closest));
        assertTrue(isAvailable(farther));

        assertEquals(1L, activeAssignmentsForDriver(closest));
    }

    @Test
    void repeatedRequestReturnsExistingAssignment() {
        UUID driverId = createDriver(0.001);
        UUID orderId = UUID.randomUUID();

        Assignment first = assignmentService.assignDriver(
                orderId,
                PICKUP_LATITUDE,
                PICKUP_LONGITUDE
        ).orElseThrow();

        Assignment second = assignmentService.assignDriver(
                orderId,
                PICKUP_LATITUDE,
                PICKUP_LONGITUDE
        ).orElseThrow();

        assertEquals(first.id(), second.id());
        assertEquals(driverId, second.driverId());

        assertEquals(1L, activeAssignmentsForDriver(driverId));
    }

    @Test
    void differentOrdersCannotClaimTheSameDriver() {
        UUID driverId = createDriver(0.001);

        var first = assignmentService.assignDriver(
                UUID.randomUUID(),
                PICKUP_LATITUDE,
                PICKUP_LONGITUDE
        );

        var second = assignmentService.assignDriver(
                UUID.randomUUID(),
                PICKUP_LATITUDE,
                PICKUP_LONGITUDE
        );

        assertTrue(first.isPresent());
        assertTrue(second.isEmpty());

        assertEquals(1L, activeAssignmentsForDriver(driverId));
    }

    @Test
    void returnsEmptyWhenNoEligibleDriverExists() {
        UUID unavailableDriver = createDriver(0.001);

        driverState.setAvailable(unavailableDriver, false);

        var result = assignmentService.assignDriver(
                UUID.randomUUID(),
                PICKUP_LATITUDE,
                PICKUP_LONGITUDE
        );

        assertTrue(result.isEmpty());
        assertEquals(0L, activeAssignmentsForDriver(unavailableDriver));
    }

    @Test
    void rollbackRemovesAssignmentAndDriverChanges() {
        UUID driverId = createDriver(0.001);
        UUID orderId = UUID.randomUUID();

        var result = assignmentService.assignDriver(
                orderId,
                PICKUP_LATITUDE,
                PICKUP_LONGITUDE
        );

        assertTrue(result.isPresent());
        assertFalse(isAvailable(driverId));

        TestTransaction.flagForRollback();
        TestTransaction.end();

        assertEquals(0L, activeAssignmentsForDriver(driverId));

        long driverCount = jdbc.sql("""
                SELECT COUNT(*)
                FROM drivers
                WHERE id = :driverId
                """)
                .param("driverId", driverId)
                .query(Long.class)
                .single();

        assertEquals(0L, driverCount);
    }

    private UUID createDriver(double latitudeOffset) {
        UUID driverId = UUID.randomUUID();

        catalog.insertDriver(
                driverId,
                "Assignment Test Driver",
                true
        );

        driverState.recordLocation(
                driverId,
                PICKUP_LATITUDE + latitudeOffset,
                PICKUP_LONGITUDE,
                OffsetDateTime.now(ZoneOffset.UTC)
        );

        driverState.setAvailable(driverId, true);

        return driverId;
    }

    private boolean isAvailable(UUID driverId) {
        return jdbc.sql("""
                SELECT available
                FROM drivers
                WHERE id = :driverId
                """)
                .param("driverId", driverId)
                .query(Boolean.class)
                .single();
    }

    private long activeAssignmentsForDriver(UUID driverId) {
        return jdbc.sql("""
                SELECT COUNT(*)
                FROM assignments
                WHERE driver_id = :driverId
                  AND status = 'ACTIVE'
                """)
                .param("driverId", driverId)
                .query(Long.class)
                .single();
    }
}