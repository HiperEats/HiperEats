-- HE-202: an operator assigns a ticket to a technician, an account of the role TECHNICIAN. An open
-- ticket has no technician; an assigned one has one. RESOLVED is the status that closing a ticket sets
-- (HE-203); it is accepted here so that a resolved ticket cannot be assigned again (HE-202).
ALTER TABLE maintenance_tickets
    ADD COLUMN technician_id BIGINT REFERENCES user_accounts (id),
    DROP CONSTRAINT maintenance_tickets_status_check,
    ADD CONSTRAINT maintenance_tickets_status_check CHECK (status IN ('OPEN', 'ASSIGNED', 'RESOLVED')),
    ADD CONSTRAINT maintenance_tickets_open_has_no_technician CHECK (status <> 'OPEN' OR technician_id IS NULL),
    ADD CONSTRAINT maintenance_tickets_assigned_has_technician CHECK (status <> 'ASSIGNED' OR technician_id IS NOT NULL);
