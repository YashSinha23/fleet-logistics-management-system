package com.logisticfleet.fleetassignmentservice.assignment;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AssignmentRepository {

    private final JdbcClient jdbc;

    public AssignmentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void lockOrder(UUID orderId) {
        jdbc.sql("""
                SELECT pg_advisory_xact_lock(
                    hashtextextended(CAST(:orderId AS text), 0)
                )
                """)
                .param("orderId", orderId)
                .query((rs, rowNum) -> true)
                .single();
    }

    public boolean isSearching(UUID orderId) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM order_assignment_requests
                    WHERE order_id = :id AND search_deadline_at > clock_timestamp())
                """).param("id", orderId).query(Boolean.class).single();
    }

    public Optional<Assignment> findActiveByOrderId(UUID orderId) {
        return jdbc.sql("""
                SELECT id, order_id, driver_id, status,
                       distance_km, driver_start_latitude,
                       driver_start_longitude, assigned_at, ended_at
                FROM assignments
                WHERE order_id = :orderId
                  AND status = 'ACTIVE'
                """)
                .param("orderId", orderId)
                .query(AssignmentRepository::mapAssignment)
                .optional();
    }

    public boolean isCancelled(UUID orderId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM cancelled_orders WHERE order_id = :orderId)")
                .param("orderId", orderId)
                .query(Boolean.class)
                .single();
    }

    boolean recordCancellation(UUID orderId, UUID eventId, OffsetDateTime cancelledAt) {
        return jdbc.sql("""
                INSERT INTO cancelled_orders (order_id, event_id, cancelled_at)
                VALUES (:orderId, :eventId, :cancelledAt)
                ON CONFLICT (order_id) DO NOTHING
                """)
                .param("orderId", orderId)
                .param("eventId", eventId)
                .param("cancelledAt", cancelledAt)
                .update() == 1;
    }

    Optional<UUID> releaseActiveDriver(UUID orderId) {
        return jdbc.sql("""
                UPDATE assignments
                SET status = 'RELEASED', ended_at = GREATEST(clock_timestamp(), assigned_at)
                WHERE order_id = :orderId AND status = 'ACTIVE'
                RETURNING driver_id
                """)
                .param("orderId", orderId)
                .query(UUID.class)
                .optional();
    }

    public Optional<LockedDriver> lockAvailableDriver(UUID driverId) {
        return jdbc.sql("""
                SELECT d.id, l.latitude, l.longitude, l.recorded_at
                FROM drivers d
                JOIN driver_locations l ON l.driver_id = d.id
                WHERE d.id = :driverId
                  AND d.available = TRUE AND d.break_until <= statement_timestamp()
                  AND NOT EXISTS (
                      SELECT 1
                      FROM assignments a
                      WHERE a.driver_id = d.id
                        AND a.status = 'ACTIVE'
                  )
                FOR UPDATE OF d, l SKIP LOCKED
                """)
                .param("driverId", driverId)
                .query((rs, rowNum) -> new LockedDriver(
                        rs.getObject("id", UUID.class),
                        rs.getDouble("latitude"),
                        rs.getDouble("longitude"),
                        rs.getObject("recorded_at", OffsetDateTime.class)
                ))
                .optional();
    }

    public Assignment create(
            UUID orderId,
            LockedDriver driver,
            double distanceKm
    ) {
        return jdbc.sql("""
                INSERT INTO assignments (
                    id,
                    order_id,
                    driver_id,
                    distance_km,
                    driver_start_latitude,
                    driver_start_longitude
                )
                VALUES (
                    :id,
                    :orderId,
                    :driverId,
                    :distanceKm,
                    :latitude,
                    :longitude
                )
                RETURNING id, order_id, driver_id, status,
                          distance_km, driver_start_latitude,
                          driver_start_longitude, assigned_at, ended_at
                """)
                .param("id", UUID.randomUUID())
                .param("orderId", orderId)
                .param("driverId", driver.driverId())
                .param("distanceKm", distanceKm)
                .param("latitude", driver.latitude())
                .param("longitude", driver.longitude())
                .query(AssignmentRepository::mapAssignment)
                .single();
    }

    private static Assignment mapAssignment(
            ResultSet rs,
            int rowNum
    ) throws SQLException {
        return new Assignment(
                rs.getObject("id", UUID.class),
                rs.getObject("order_id", UUID.class),
                rs.getObject("driver_id", UUID.class),
                rs.getString("status"),
                rs.getDouble("distance_km"),
                rs.getDouble("driver_start_latitude"),
                rs.getDouble("driver_start_longitude"),
                rs.getObject("assigned_at", OffsetDateTime.class),
                rs.getObject("ended_at", OffsetDateTime.class)
        );
    }

    public record LockedDriver(
            UUID driverId,
            double latitude,
            double longitude,
            OffsetDateTime recordedAt
    ) {
    }
}
