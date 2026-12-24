CREATE TABLE driver_location_reports (
    event_id UUID PRIMARY KEY,
    driver_id UUID NOT NULL,
    latitude DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    recorded_at TIMESTAMPTZ NOT NULL,
    accepted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX reports_driver_time ON driver_location_reports (driver_id, recorded_at DESC);
CREATE INDEX reports_retention ON driver_location_reports (accepted_at);

CREATE TABLE trip_milestones (
    event_id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    assignment_id UUID NOT NULL,
    driver_id UUID NOT NULL,
    milestone TEXT NOT NULL CHECK (milestone IN ('PickupReached', 'DeliveryReached')),
    latitude DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    reached_at TIMESTAMPTZ NOT NULL,
    accepted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (assignment_id, milestone)
);

CREATE INDEX milestones_order ON trip_milestones (order_id);

CREATE TABLE tracking_processed_events (
    consumer_name TEXT NOT NULL,
    event_id UUID NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (consumer_name, event_id)
);

CREATE TABLE tracking_outbox (
    event_id UUID PRIMARY KEY,
    topic TEXT NOT NULL,
    event_key UUID NOT NULL,
    payload JSONB NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMPTZ
);

CREATE INDEX tracking_outbox_pending ON tracking_outbox (created_at, event_id)
    WHERE published_at IS NULL;
