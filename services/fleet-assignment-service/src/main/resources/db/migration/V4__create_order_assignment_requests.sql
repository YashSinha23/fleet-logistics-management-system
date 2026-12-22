CREATE TABLE order_assignment_requests (
    order_id UUID PRIMARY KEY,
    event_id UUID NOT NULL UNIQUE,
    payload JSONB NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    assignment_id UUID REFERENCES assignments(id)
);
