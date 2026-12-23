ALTER TABLE order_assignment_requests
    ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE INDEX idx_order_assignment_requests_due
    ON order_assignment_requests (next_attempt_at, order_id)
    WHERE assignment_id IS NULL;
