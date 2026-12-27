package com.logisticfleet.fleetassignmentservice.driver;

import com.uber.h3core.H3Core;
import com.uber.h3core.PolygonToCellsFlags;
import com.uber.h3core.util.LatLng;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;

@Component
public class DriverCells implements ApplicationRunner {
    static final int RESOLUTION = 8;
    private static final H3Core H3 = load();
    private final JdbcClient db;

    public DriverCells(JdbcClient db) {
        this.db = db;
    }

    private static H3Core load() {
        try {
            return H3Core.newInstance();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static long cell(double lat, double lon) {
        return cell(lat, lon, RESOLUTION);
    }

    static long cell(double lat, double lon, int resolution) {
        return H3.latLngToCell(lat, lon, resolution);
    }

    static List<Long> cover(double lat, double lon, int resolution) {
        // Bound the spherical cap, including cells that only touch its enclosing box.
        // Use the original scan near the poles or across the antimeridian.
        if (Math.abs(lat) > 80) return List.of();
        double angle = DriverRankingService.MAX_PICKUP_DISTANCE_KM / DriverRankingService.EARTH_RADIUS_KM;
        double dy = Math.toDegrees(angle) + 0.0001;
        double dx = Math.toDegrees(Math.asin(Math.sin(angle) / Math.cos(Math.toRadians(lat)))) + 0.0001;
        if (Math.abs(lon) + dx >= 180) return List.of();
        return H3.polygonToCellsExperimental(List.of(
                new LatLng(lat - dy, lon - dx), new LatLng(lat - dy, lon + dx),
                new LatLng(lat + dy, lon + dx), new LatLng(lat + dy, lon - dx)),
                List.of(), resolution, PolygonToCellsFlags.containment_overlapping);
    }

    @Override
    public void run(ApplicationArguments args) {
        // A concurrent GPS write wins. Unindexed locations remain searchable during upgrades.
        record Point(UUID id, double lat, double lon) {}
        db.sql("SELECT driver_id, latitude, longitude FROM driver_locations WHERE h3_cell IS NULL")
                .query((rs, row) -> new Point(rs.getObject(1, UUID.class), rs.getDouble(2), rs.getDouble(3)))
                .list().forEach(p -> db.sql("""
                        UPDATE driver_locations SET h3_cell = ?
                        WHERE driver_id = ? AND h3_cell IS NULL AND latitude = ? AND longitude = ?
                        """).param(cell(p.lat(), p.lon())).param(p.id()).param(p.lat()).param(p.lon()).update());
    }
}
