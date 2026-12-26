-- Keep the operator's availability flag independent of a temporary simulated break.
ALTER TABLE drivers ADD COLUMN break_until TIMESTAMPTZ NOT NULL DEFAULT '-infinity';
