CREATE TABLE orders (
                        id UUID PRIMARY KEY,
                        customer_id UUID NOT NULL,

                        pickup_address TEXT NOT NULL,
                        pickup_latitude NUMERIC(9, 6) NOT NULL,
                        pickup_longitude NUMERIC(9, 6) NOT NULL,

                        delivery_address TEXT NOT NULL,
                        delivery_latitude NUMERIC(9, 6) NOT NULL,
                        delivery_longitude NUMERIC(9, 6) NOT NULL,

                        status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
                        created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                        CONSTRAINT ck_orders_pickup_address
                            CHECK (btrim(pickup_address) <> ''),
                        CONSTRAINT ck_orders_delivery_address
                            CHECK (btrim(delivery_address) <> ''),
                        CONSTRAINT ck_orders_pickup_coordinates
                            CHECK (pickup_latitude BETWEEN -90 AND 90
                                AND pickup_longitude BETWEEN -180 AND 180),
                        CONSTRAINT ck_orders_delivery_coordinates
                            CHECK (delivery_latitude BETWEEN -90 AND 90
                                AND delivery_longitude BETWEEN -180 AND 180),
                        CONSTRAINT ck_orders_status
                            CHECK (status IN (
                                              'PENDING', 'ASSIGNED', 'IN_TRANSIT', 'DELIVERED', 'CANCELLED'
                                ))
);

CREATE INDEX idx_orders_customer_created_at
    ON orders (customer_id, created_at DESC);

CREATE INDEX idx_orders_status_created_at
    ON orders (status, created_at DESC);