CREATE TABLE processed_driver_assigned_events (
    event_id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
