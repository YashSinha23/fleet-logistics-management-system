CREATE TABLE customer_notifications (
    id UUID PRIMARY KEY REFERENCES trip_milestones(event_id),
    customer_id UUID NOT NULL,
    order_id UUID NOT NULL,
    assignment_id UUID NOT NULL,
    type TEXT NOT NULL CHECK (type IN ('PARCEL_PICKED_UP', 'PARCEL_DELIVERED')),
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (assignment_id, type)
);

CREATE INDEX customer_notifications_inbox
    ON customer_notifications (customer_id, created_at DESC, id DESC);

CREATE TABLE dispatcher_alerts (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id UUID NOT NULL,
    assignment_id UUID NOT NULL,
    driver_id UUID NOT NULL,
    opened_at TIMESTAMPTZ NOT NULL,
    resolved_at TIMESTAMPTZ,
    CHECK (resolved_at >= opened_at)
);

CREATE UNIQUE INDEX dispatcher_alerts_one_open_per_assignment
    ON dispatcher_alerts (assignment_id) WHERE resolved_at IS NULL;

CREATE INDEX dispatcher_alerts_history ON dispatcher_alerts (opened_at DESC, id DESC);
