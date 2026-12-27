package com.logisticfleet.fleetassignmentservice.driver;

import com.logisticfleet.fleetassignmentservice.catalog.FleetCatalogRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@Transactional
class DriverStateRepositoryTests {

    @Autowired
    private FleetCatalogRepository catalog;

    @Autowired
    private DriverStateRepository state;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void savesNewerPositionAndKeepsItWhenOlderOrEqualUpdatesArrive() {
        UUID driverId = UUID.randomUUID();
        catalog.insertDriver(driverId, "Location test driver", true);

        assertFalse(isAvailable(driverId));
        state.setAvailable(driverId, true);
        assertTrue(isAvailable(driverId));

        OffsetDateTime first = OffsetDateTime.parse("2026-12-16T12:00:00Z");
        OffsetDateTime latest = first.plusSeconds(30);

        assertTrue(state.initializeLocation(driverId, 40.7527, -73.9842, first));
        assertTrue(state.recordLocation(driverId, 40.7540, -73.9830, latest));
        assertFalse(state.recordLocation(driverId, 40.7527, -73.9842, first));
        assertFalse(state.recordLocation(driverId, 40.7530, -73.9840, latest));
        assertFalse(state.initializeLocation(
                driverId, 40.7527, -73.9842, latest.plusMinutes(1)));

        long matchingRows = jdbc.sql("""
                SELECT COUNT(*)
                FROM driver_locations
                WHERE driver_id = :driverId
                  AND latitude = :latitude
                  AND longitude = :longitude
                  AND recorded_at = :recordedAt
                """)
                .param("driverId", driverId)
                .param("latitude", 40.7540)
                .param("longitude", -73.9830)
                .param("recordedAt", latest)
                .query(Long.class)
                .single();

        assertEquals(1L, matchingRows);
    }

    @Test
    void backfillsLegacyRowsAndMovesTheCellOnlyForNewerGps() {
        UUID id = UUID.randomUUID();
        catalog.insertDriver(id, "Legacy driver", true);
        OffsetDateTime first = OffsetDateTime.parse("2000-01-01T12:00:00Z");
        jdbc.sql("INSERT INTO driver_locations(driver_id, latitude, longitude, recorded_at) VALUES (?, 40, -74, ?)")
                .param(id).param(first).update();
        new DriverCells(jdbc).run(null);
        assertEquals(DriverCells.cell(40, -74), storedCell(id));
        assertTrue(state.recordLocation(id, 41, -73, first.plusSeconds(10)));
        assertFalse(state.recordLocation(id, 40, -74, first));
        assertEquals(DriverCells.cell(41, -73), storedCell(id));
    }

    private long storedCell(UUID id) {
        return jdbc.sql("SELECT h3_cell FROM driver_locations WHERE driver_id = ?")
                .param(id).query(Long.class).single();
    }

    private boolean isAvailable(UUID driverId) {
        return jdbc.sql("SELECT available FROM drivers WHERE id = :driverId")
                .param("driverId", driverId)
                .query(Boolean.class)
                .single();
    }
}