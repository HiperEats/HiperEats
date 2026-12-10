-- The charges to the hypermarket chain (HE-204, BR7): the overtime of an ended use, paid through Stripe in
-- test mode. A charge is PENDING until Stripe answers, then PAID with its Stripe reference, or FAILED when
-- Stripe refuses it or does not answer; a failed charge is not retried in the MVP. Nothing is billed to a
-- courier. The damage charges (BR11, HE-205) add their own type.
CREATE TABLE charges (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    booking_id       BIGINT NOT NULL REFERENCES bookings (id) ON DELETE CASCADE,
    type             VARCHAR(20) NOT NULL CHECK (type IN ('OVERTIME')),
    amount           NUMERIC(8, 2) NOT NULL CHECK (amount > 0),
    currency         CHAR(3) NOT NULL DEFAULT 'EUR' CHECK (currency = 'EUR'),
    status           VARCHAR(10) NOT NULL CHECK (status IN ('PENDING', 'PAID', 'FAILED')),
    stripe_reference VARCHAR(100),
    created_at       TIMESTAMPTZ NOT NULL,
    CONSTRAINT charges_one_per_use_and_type UNIQUE (booking_id, type),
    CONSTRAINT charges_paid_has_reference CHECK ((status = 'PAID') = (stripe_reference IS NOT NULL))
);

CREATE INDEX charges_created_at_idx ON charges (created_at DESC);
