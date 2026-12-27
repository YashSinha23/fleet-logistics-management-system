package com.logisticfleet.fleetassignmentservice.driver;

import com.logisticfleet.fleetassignmentservice.catalog.FleetCatalogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
class DriverRankingServiceTests {

    private static final double PICKUP_LATITUDE = 40.7527;
    private static final double PICKUP_LONGITUDE = -73.9842;
    private static final OffsetDateTime AS_OF =
            OffsetDateTime.parse("2000-01-01T12:00:00Z");

    @Autowired
    private FleetCatalogRepository catalog;

    @Autowired
    private DriverStateRepository driverState;

    @Autowired
    private DriverRankingService ranking;

    @Test
    void ranksEligibleDriversAndExcludesUnavailableStaleOrDistantDrivers() {
        UUID tieFirst = UUID.fromString("30000000-0000-0000-0000-000000000001");
        UUID tieSecond = UUID.fromString("30000000-0000-0000-0000-000000000002");
        UUID justInside = UUID.randomUUID();

        // Insert the equal-distance drivers in reverse UUID order.
        addDriver(tieSecond, PICKUP_LATITUDE, PICKUP_LONGITUDE + 0.01, true, AS_OF);
        addDriver(tieFirst, PICKUP_LATITUDE, PICKUP_LONGITUDE + 0.01, true, AS_OF);
        addDriver(justInside, PICKUP_LATITUDE + 0.0449, PICKUP_LONGITUDE,
                true, AS_OF.minusSeconds(90));

        // A little over 5 km away.
        addDriver(UUID.randomUUID(), PICKUP_LATITUDE + 0.0451, PICKUP_LONGITUDE,
                true, AS_OF);
        // At the pickup, but stale, unavailable, or future-dated.
        addDriver(UUID.randomUUID(), PICKUP_LATITUDE, PICKUP_LONGITUDE,
                true, AS_OF.minusSeconds(91));
        addDriver(UUID.randomUUID(), PICKUP_LATITUDE, PICKUP_LONGITUDE,
                false, AS_OF);
        addDriver(UUID.randomUUID(), PICKUP_LATITUDE, PICKUP_LONGITUDE,
                true, AS_OF.plusSeconds(1));

        UUID noLocation = UUID.randomUUID();
        catalog.insertDriver(noLocation, "Ranking test without a location", true);
        driverState.setAvailable(noLocation, true);

        List<DriverRankingService.RankedDriver> ranked =
                ranking.rankDrivers(PICKUP_LATITUDE, PICKUP_LONGITUDE, AS_OF);

        assertEquals(List.of(tieFirst, tieSecond, justInside),
                ranked.stream().map(DriverRankingService.RankedDriver::driverId).toList());
        assertEquals(0.84, ranked.get(0).distanceKm(), 0.01);
        assertEquals(4.99, ranked.get(2).distanceKm(), 0.01);

        assertTrue(ranking.rankDrivers(
                PICKUP_LATITUDE, PICKUP_LONGITUDE, AS_OF.plusSeconds(100)).isEmpty());
    }

    @Autowired
    private org.springframework.jdbc.core.simple.JdbcClient db;

    @Test
    void comparesIndexedRankingsWithFullScan() {
        var random = new java.util.Random(66);
        for (int i = 0; i < 100; i++) {
            addDriver(UUID.randomUUID(), PICKUP_LATITUDE + random.nextDouble(-0.12, 0.12),
                    PICKUP_LONGITUDE + random.nextDouble(-0.15, 0.15), true, AS_OF);
        }
        var expected = ranking.rankDrivers(PICKUP_LATITUDE, PICKUP_LONGITUDE, AS_OF, List.of());
        assertTrue(!expected.isEmpty());
        for (int resolution : new int[]{0, 7, 8, 9}) {
            if (resolution != 0) {
                for (var d : driverState.findAvailableWithLocationBetween(AS_OF, AS_OF, List.of())) {
                    db.sql("UPDATE driver_locations SET h3_cell = ? WHERE driver_id = ?")
                            .param(DriverCells.cell(d.latitude(), d.longitude(), resolution))
                            .param(d.driverId()).update();
                }
            }
            long[] nanos = new long[11];
            for (int i = 0; i < nanos.length; i++) {
                long start = System.nanoTime();
                List<Long> cells = resolution == 0 ? List.of()
                        : DriverCells.cover(PICKUP_LATITUDE, PICKUP_LONGITUDE, resolution);
                var actual = ranking.rankDrivers(PICKUP_LATITUDE, PICKUP_LONGITUDE, AS_OF, cells);
                nanos[i] = System.nanoTime() - start;
                assertEquals(expected, actual);
                if (i == 10) {
                    java.util.Arrays.sort(nanos);
                    System.out.printf("Search resolution=%d cells=%d hits=%d median=%.3fms%n",
                            resolution, cells.size(), actual.size(), nanos[5] / 1e6);
                }
            }
        }
    }

    @Test
    void coversFiveKmBoundaryInEveryDirection() {
        double lat = Math.toRadians(PICKUP_LATITUDE);
        double arc = 5.0 / 6371.0088;
        for (int resolution : new int[]{7, 8, 9}) {
            var cells = DriverCells.cover(PICKUP_LATITUDE, PICKUP_LONGITUDE, resolution);
            for (int degrees = 0; degrees < 360; degrees++) {
                double heading = Math.toRadians(degrees);
                double y = Math.asin(Math.sin(lat) * Math.cos(arc)
                        + Math.cos(lat) * Math.sin(arc) * Math.cos(heading));
                double x = Math.atan2(Math.sin(heading) * Math.sin(arc) * Math.cos(lat),
                        Math.cos(arc) - Math.sin(lat) * Math.sin(y));
                assertTrue(cells.contains(DriverCells.cell(Math.toDegrees(y),
                        PICKUP_LONGITUDE + Math.toDegrees(x), resolution)));
            }
        }
    }

    private void addDriver(
            UUID id, double latitude, double longitude,
            boolean available, OffsetDateTime recordedAt
    ) {
        catalog.insertDriver(id, "Ranking test driver", true);
        driverState.setAvailable(id, available);
        driverState.recordLocation(id, latitude, longitude, recordedAt);
    }
}