-- Preserve pre-upgrade retry schedules. Legacy requests have no initial search window.
ALTER TABLE order_assignment_requests ADD COLUMN search_deadline_at TIMESTAMPTZ,
    ADD CONSTRAINT search_before_assignment CHECK (
        search_deadline_at IS NULL OR (
            search_deadline_at BETWEEN received_at + INTERVAL '5 seconds'
                                   AND received_at + INTERVAL '15 seconds'
            AND next_attempt_at >= search_deadline_at
        )
    );
