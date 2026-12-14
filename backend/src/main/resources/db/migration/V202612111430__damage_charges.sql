-- HE-203, BR11: a scooter damaged by negligence, or missing, is charged to the chain at its contract value,
-- one charge per ticket. The ticket keeps what the technician recorded when closing it. The damage charge is
-- linked to its ticket, not to a use; the overtime charges of HE-204 stay linked to their use.
-- A ticket with a charge cannot be deleted (RESTRICT): a financial record never disappears with the ticket.
ALTER TABLE maintenance_tickets
    ADD COLUMN damage VARCHAR(20) NOT NULL DEFAULT 'NONE'
        CHECK (damage IN ('NONE', 'NEGLIGENCE', 'MISSING'));

ALTER TABLE charges
    ALTER COLUMN booking_id DROP NOT NULL,
    ADD COLUMN maintenance_ticket_id BIGINT REFERENCES maintenance_tickets (id) ON DELETE RESTRICT,
    DROP CONSTRAINT charges_type_check,
    ADD CONSTRAINT charges_type_check CHECK (type IN ('OVERTIME', 'DAMAGE')),
    ADD CONSTRAINT charges_one_per_ticket_and_type UNIQUE (maintenance_ticket_id, type),
    ADD CONSTRAINT charges_overtime_has_use CHECK ((type = 'OVERTIME') = (booking_id IS NOT NULL)),
    ADD CONSTRAINT charges_damage_has_ticket CHECK ((type = 'DAMAGE') = (maintenance_ticket_id IS NOT NULL));
