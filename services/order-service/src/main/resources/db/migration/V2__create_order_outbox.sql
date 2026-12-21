CREATE TABLE order_outbox (
                              event_id UUID PRIMARY KEY,
                              order_id UUID NOT NULL REFERENCES orders(id),
                              topic TEXT NOT NULL,
                              payload JSONB NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
                              created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                              published_at TIMESTAMPTZ
);

CREATE INDEX idx_order_outbox_pending
    ON order_outbox (created_at, event_id)
    WHERE published_at IS NULL;