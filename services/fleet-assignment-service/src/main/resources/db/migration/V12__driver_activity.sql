ALTER TABLE driver_locations ADD COLUMN idle_activity TEXT
    CHECK (idle_activity IN ('ROAMING', 'WAITING', 'REPOSITIONING'));
ALTER TABLE assignments ADD COLUMN pickup_accepted_at TIMESTAMPTZ;

-- GPS freshness is independent of work. Include drivers without a usable fix.
CREATE VIEW fleet_driver_activity AS
SELECT d.id AS driver_id, l.latitude, l.longitude, l.recorded_at,
       a.id AS assignment_id, a.order_id,
       CASE
           WHEN a.pickup_accepted_at IS NOT NULL THEN 'DELIVERING'
           WHEN a.id IS NOT NULL THEN 'ASSIGNED'
           WHEN d.break_until > statement_timestamp() THEN 'ON_BREAK'
           WHEN NOT d.available THEN 'UNAVAILABLE'
           ELSE COALESCE(l.idle_activity, 'UNKNOWN')
       END AS activity
FROM drivers d
LEFT JOIN driver_locations l ON l.driver_id = d.id
LEFT JOIN assignments a ON a.driver_id = d.id AND a.status = 'ACTIVE';
