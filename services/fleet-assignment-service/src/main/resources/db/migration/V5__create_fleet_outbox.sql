CREATE TABLE fleet_outbox (
    event_id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    assignment_id UUID NOT NULL REFERENCES assignments(id),
    topic TEXT NOT NULL,
    payload JSONB NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMPTZ
);

CREATE INDEX idx_fleet_outbox_pending
    ON fleet_outbox (created_at, event_id)
    WHERE published_at IS NULL;

-- Recover active claims created before the Fleet outbox existed.
WITH existing_claims AS MATERIALIZED (
    SELECT gen_random_uuid() AS event_id,
           a.id AS assignment_id, a.order_id, a.driver_id, a.assigned_at,
           a.driver_start_latitude, a.driver_start_longitude, a.distance_km,
           r.payload AS order_payload
    FROM order_assignment_requests r
    JOIN assignments a ON a.id = r.assignment_id AND a.order_id = r.order_id
    WHERE a.status = 'ACTIVE'
)
INSERT INTO fleet_outbox (event_id, order_id, assignment_id, topic, payload)
SELECT event_id, order_id, assignment_id, 'fleet.events.v1',
       jsonb_build_object(
           'eventId', event_id,
           'eventType', 'DriverAssigned',
           'schemaVersion', 1,
           'occurredAt', to_char(assigned_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'),
           'orderId', order_id,
           'assignmentId', assignment_id,
           'driverId', driver_id,
           'driverStart', jsonb_build_object(
               'latitude', driver_start_latitude,
               'longitude', driver_start_longitude
           ),
           'pickup', order_payload -> 'pickup',
           'delivery', order_payload -> 'delivery',
           'straightLineDistanceMeters', distance_km::numeric * 1000
       )
FROM existing_claims;
