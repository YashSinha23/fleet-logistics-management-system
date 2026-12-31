-- Older snapshots have no recorded road duration. Never infer it from today's settings.
ALTER TABLE order_initial_quotes ADD COLUMN drive_seconds NUMERIC
    CHECK (drive_seconds > 0 AND drive_seconds < 'Infinity'::numeric);

CREATE TABLE order_eta_outcomes (
    order_id UUID PRIMARY KEY REFERENCES order_initial_quotes(order_id),
    assignment_id UUID NOT NULL,
    pickup_accepted_at TIMESTAMPTZ NOT NULL,
    delivery_accepted_at TIMESTAMPTZ
);

-- Operational elapsed time includes reporting delays and reflects simulation speed.
-- Keep it separate from Tracking's measured synthetic trip durations.
CREATE VIEW order_eta_history AS
SELECT q.order_id, r.assignment_id, q.quoted_at, q.distance_meters, q.drive_seconds,
       q.eta_min_seconds, q.eta_max_seconds, o.status,
       r.pickup_accepted_at, r.delivery_accepted_at,
       CASE WHEN r.delivery_accepted_at >= r.pickup_accepted_at
                  AND r.pickup_accepted_at >= q.quoted_at
            THEN EXTRACT(EPOCH FROM r.delivery_accepted_at - q.quoted_at)
       END AS observed_elapsed_seconds
FROM order_initial_quotes q
JOIN orders o ON o.id = q.order_id
LEFT JOIN order_eta_outcomes r ON r.order_id = q.order_id;
