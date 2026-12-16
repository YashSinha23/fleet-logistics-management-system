CREATE TABLE drivers (
                         id UUID PRIMARY KEY,
                         display_name TEXT NOT NULL CHECK (btrim(display_name) <> ''),
                         simulated BOOLEAN NOT NULL DEFAULT FALSE,
                         created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE vehicles (
                          id UUID PRIMARY KEY,
                          driver_id UUID NOT NULL UNIQUE REFERENCES drivers(id),
                          registration_code VARCHAR(32) NOT NULL UNIQUE,
                          vehicle_type VARCHAR(24) NOT NULL CHECK (btrim(vehicle_type) <> ''),
                          created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);