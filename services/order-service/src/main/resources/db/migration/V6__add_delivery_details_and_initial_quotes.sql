CREATE TABLE order_delivery_details (
    order_id UUID PRIMARY KEY REFERENCES orders(id),
    -- orders.customer_id identifies the sender. Preserve the name used at booking.
    sender_full_name VARCHAR(150) NOT NULL CHECK (sender_full_name ~ '[^[:space:]]'),
    recipient_type TEXT NOT NULL CHECK (recipient_type IN ('SELF', 'OTHER')),
    recipient_full_name VARCHAR(150),
    pickup_unit TEXT CHECK (pickup_unit ~ '[^[:space:]]'),
    delivery_unit TEXT CHECK (delivery_unit ~ '[^[:space:]]'),
    pickup_instructions TEXT CHECK (pickup_instructions ~ '[^[:space:]]'),
    delivery_instructions TEXT CHECK (delivery_instructions ~ '[^[:space:]]'),

    -- SELF always uses the sender snapshot, even after a later profile edit.
    CONSTRAINT ck_delivery_recipient CHECK (
        (recipient_type = 'SELF' AND recipient_full_name IS NULL)
        OR (recipient_type = 'OTHER' AND recipient_full_name IS NOT NULL
            AND recipient_full_name ~ '[^[:space:]]')
    )
);

-- Snapshot of the initial quote attached at booking. No rows needed for legacy orders.
CREATE TABLE order_initial_quotes (
    order_id UUID PRIMARY KEY REFERENCES orders(id),
    distance_meters NUMERIC NOT NULL CHECK (distance_meters > 0 AND distance_meters < 'Infinity'::numeric),
    base_fee_cents INTEGER NOT NULL CHECK (base_fee_cents >= 0),
    rate_cents_per_mile INTEGER NOT NULL CHECK (rate_cents_per_mile >= 0),
    distance_fee_cents INTEGER NOT NULL CHECK (distance_fee_cents >= 0),
    total_cents BIGINT GENERATED ALWAYS AS (base_fee_cents::bigint + distance_fee_cents) STORED,
    eta_min_seconds INTEGER NOT NULL CHECK (eta_min_seconds >= 0),
    eta_max_seconds INTEGER NOT NULL CHECK (eta_max_seconds > 0 AND eta_max_seconds >= eta_min_seconds),
    quoted_at TIMESTAMPTZ NOT NULL
);
