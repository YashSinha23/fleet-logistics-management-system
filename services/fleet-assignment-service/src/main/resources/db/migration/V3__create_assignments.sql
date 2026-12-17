CREATE TABLE assignments (
                             id UUID PRIMARY KEY,

                             order_id UUID NOT NULL,

                             driver_id UUID NOT NULL
                                 REFERENCES drivers(id),

                             status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
                                 CHECK (status IN ('ACTIVE', 'COMPLETED', 'RELEASED')),

                             distance_km DOUBLE PRECISION NOT NULL
                                 CHECK (distance_km BETWEEN 0 AND 5),

                             driver_start_latitude DOUBLE PRECISION NOT NULL
                                 CHECK (driver_start_latitude BETWEEN -90 AND 90),

                             driver_start_longitude DOUBLE PRECISION NOT NULL
                                 CHECK (driver_start_longitude BETWEEN -180 AND 180),

                             assigned_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),

                             ended_at TIMESTAMPTZ,

                             CONSTRAINT valid_assignment_end
                                 CHECK (
                                     (status = 'ACTIVE' AND ended_at IS NULL)
                                         OR
                                     (status IN ('COMPLETED', 'RELEASED')
                                         AND ended_at IS NOT NULL)
                                     ),

                             CONSTRAINT valid_assignment_time
                                 CHECK (ended_at IS NULL OR ended_at >= assigned_at)
);

CREATE UNIQUE INDEX uq_active_assignment_driver
    ON assignments(driver_id)
    WHERE status = 'ACTIVE';

CREATE UNIQUE INDEX uq_active_assignment_order
    ON assignments(order_id)
    WHERE status = 'ACTIVE';