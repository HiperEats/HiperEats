-- Bookings of scooters by couriers (HE-32): a use, or a reservation (HE-33) that becomes a use.
-- A booking keeps the delivery it is for (address as text, distance in km sent by the client until
-- HE-215) and the shift it was made in. Ending a use (HE-34) and cancelling a reservation (HE-38) add
-- their own statuses and columns.

CREATE TABLE bookings (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    courier_id           BIGINT        NOT NULL REFERENCES user_accounts (id) ON DELETE CASCADE,
    scooter_code         VARCHAR(32)   NOT NULL REFERENCES scooters (code),
    status               VARCHAR(20)   NOT NULL CHECK (status IN ('RESERVED', 'IN_USE')),
    delivery_address     TEXT          NOT NULL,
    delivery_distance_km NUMERIC(6, 2) NOT NULL CHECK (delivery_distance_km > 0),
    shift_id             BIGINT        NOT NULL REFERENCES shifts (id) ON DELETE CASCADE,
    reserved_at          TIMESTAMPTZ,
    started_at           TIMESTAMPTZ,
    CONSTRAINT bookings_reserved_has_time CHECK (status <> 'RESERVED' OR reserved_at IS NOT NULL),
    CONSTRAINT bookings_in_use_has_start CHECK (status <> 'IN_USE' OR started_at IS NOT NULL)
);

-- BR4: a courier has at most one active booking (a reservation or a use) at a time; this index is
-- the last guard against two concurrent requests of the same courier.
CREATE UNIQUE INDEX bookings_one_active_per_courier ON bookings (courier_id)
    WHERE status IN ('RESERVED', 'IN_USE');

-- A scooter has at most one active booking at a time.
CREATE UNIQUE INDEX bookings_one_active_per_scooter ON bookings (scooter_code)
    WHERE status IN ('RESERVED', 'IN_USE');
