-- Shifts of the couriers (HE-214). They are loaded as data (shift planning is out of scope); BR3
-- checks that a moment is inside a shift, from starts_at included to ends_at excluded.
-- A courier's shifts go with the courier's account.

CREATE TABLE shifts (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    courier_id BIGINT      NOT NULL REFERENCES user_accounts (id) ON DELETE CASCADE,
    starts_at  TIMESTAMPTZ NOT NULL,
    ends_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT shifts_end_after_start CHECK (ends_at > starts_at),
    -- also the index of the query "the courier's shifts that start between two moments"
    CONSTRAINT shifts_one_start_per_courier UNIQUE (courier_id, starts_at)
);
