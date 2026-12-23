CREATE TABLE cancelled_orders (
    order_id UUID PRIMARY KEY,
    event_id UUID NOT NULL UNIQUE,
    cancelled_at TIMESTAMPTZ NOT NULL
);
