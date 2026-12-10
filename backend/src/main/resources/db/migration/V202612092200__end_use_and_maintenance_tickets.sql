-- Ending a use (HE-34).

-- BR12: the position of each store, the centre of its parking area. A store without one cannot end
-- uses until the operator places it; the demo stores are placed by the demo data (db/demo).
ALTER TABLE stores
    ADD COLUMN latitude  DOUBLE PRECISION CHECK (latitude BETWEEN -90 AND 90),
    ADD COLUMN longitude DOUBLE PRECISION CHECK (longitude BETWEEN -180 AND 180),
    ADD CONSTRAINT stores_position_complete CHECK ((latitude IS NULL) = (longitude IS NULL));

-- An ended use keeps when it ended and what its overtime costs the chain, in euros (BR7).
ALTER TABLE bookings
    ADD COLUMN ended_at        TIMESTAMPTZ,
    ADD COLUMN overtime_charge NUMERIC(8, 2) CHECK (overtime_charge >= 0),
    DROP CONSTRAINT bookings_status_check,
    -- EXPIRED is the status of HE-33 (#64), which replaces this same constraint: both keep all four,
    -- whichever migration runs last.
    ADD CONSTRAINT bookings_status_check CHECK (status IN ('RESERVED', 'IN_USE', 'EXPIRED', 'ENDED')),
    ADD CONSTRAINT bookings_ended_has_end CHECK (
        status <> 'ENDED' OR (started_at IS NOT NULL AND ended_at IS NOT NULL AND overtime_charge IS NOT NULL));

-- BR8: a ticket is opened when a use ends with low battery or after a fault. The SLA deadline (BR9),
-- the technician (HE-202) and closing the ticket (HE-203) add their own columns and statuses.
CREATE TABLE maintenance_tickets (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    scooter_code VARCHAR(32) NOT NULL REFERENCES scooters (code),
    reason       VARCHAR(20) NOT NULL CHECK (reason IN ('LOW_BATTERY', 'FAULT')),
    fault_code   TEXT,
    status       VARCHAR(20) NOT NULL CHECK (status IN ('OPEN')),
    opened_at    TIMESTAMPTZ NOT NULL,
    booking_id   BIGINT REFERENCES bookings (id) ON DELETE SET NULL,
    CONSTRAINT maintenance_tickets_fault_has_code CHECK ((reason = 'FAULT') = (fault_code IS NOT NULL))
);

CREATE INDEX maintenance_tickets_scooter_code_idx ON maintenance_tickets (scooter_code);
