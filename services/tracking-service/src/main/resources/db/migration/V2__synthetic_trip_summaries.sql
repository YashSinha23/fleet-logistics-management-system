-- One immutable observation per validated synthetic delivery. Independent of raw GPS retention.
CREATE TABLE synthetic_trip_summaries (
    trip_id UUID PRIMARY KEY,
    assignment_id UUID NOT NULL UNIQUE,
    order_id UUID NOT NULL,
    driver_id UUID NOT NULL,
    delivery_event_id UUID NOT NULL UNIQUE REFERENCES trip_milestones(event_id),
    data_source TEXT NOT NULL DEFAULT 'SIMULATED' CHECK (data_source = 'SIMULATED'),
    order_created_at TIMESTAMPTZ NOT NULL,
    assigned_at TIMESTAMPTZ NOT NULL,
    pickup_latitude NUMERIC(9,6) NOT NULL CHECK (pickup_latitude BETWEEN -90 AND 90),
    pickup_longitude NUMERIC(9,6) NOT NULL CHECK (pickup_longitude BETWEEN -180 AND 180),
    delivery_latitude NUMERIC(9,6) NOT NULL CHECK (delivery_latitude BETWEEN -90 AND 90),
    delivery_longitude NUMERIC(9,6) NOT NULL CHECK (delivery_longitude BETWEEN -180 AND 180),
    road_meters DOUBLE PRECISION NOT NULL CHECK (road_meters > 0),
    estimated_seconds DOUBLE PRECISION NOT NULL CHECK (estimated_seconds > 0),
    actual_seconds DOUBLE PRECISION NOT NULL CHECK (actual_seconds > 0),
    wait_seconds INTEGER NOT NULL CHECK (wait_seconds >= 0),
    pickup_delay_seconds INTEGER NOT NULL CHECK (pickup_delay_seconds >= 0),
    delivery_delay_seconds INTEGER NOT NULL CHECK (delivery_delay_seconds >= 0),
    completed_at TIMESTAMPTZ NOT NULL,
    CHECK (order_created_at <= assigned_at AND assigned_at <= completed_at)
);

CREATE INDEX synthetic_trips_order ON synthetic_trip_summaries(order_id);

-- trip_id is a join key. Only information available when routing the assignment belongs here.
CREATE VIEW synthetic_trip_features AS
SELECT trip_id, data_source, assigned_at,
       EXTRACT(HOUR FROM assigned_at AT TIME ZONE 'America/New_York')::integer AS assignment_hour_nyc,
       EXTRACT(EPOCH FROM assigned_at - order_created_at) AS assignment_seconds,
       pickup_latitude, pickup_longitude, delivery_latitude, delivery_longitude,
       road_meters, estimated_seconds
FROM synthetic_trip_summaries;

CREATE VIEW synthetic_trip_outcomes AS
SELECT trip_id, data_source, actual_seconds, wait_seconds,
       pickup_delay_seconds, delivery_delay_seconds,
       actual_seconds - estimated_seconds AS over_estimate_seconds, completed_at
FROM synthetic_trip_summaries;
