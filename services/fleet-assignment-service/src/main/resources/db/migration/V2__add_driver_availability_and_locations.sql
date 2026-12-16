ALTER TABLE drivers
    ADD COLUMN available BOOLEAN NOT NULL DEFAULT FALSE;

CREATE TABLE driver_locations (
                                  driver_id UUID PRIMARY KEY REFERENCES drivers(id),
                                  latitude DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
                                  longitude DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
                                  recorded_at TIMESTAMPTZ NOT NULL
);