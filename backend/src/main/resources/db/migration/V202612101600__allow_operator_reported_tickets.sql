-- An operator, or a technician, sends an available scooter to maintenance (HE-200, BR8): the ticket
-- keeps the problem as they wrote it. The other tickets have no description.
ALTER TABLE maintenance_tickets
    ADD COLUMN description VARCHAR(500),
    DROP CONSTRAINT maintenance_tickets_reason_check,
    ADD CONSTRAINT maintenance_tickets_reason_check CHECK (reason IN ('LOW_BATTERY', 'FAULT', 'OPERATOR_REPORT')),
    ADD CONSTRAINT maintenance_tickets_operator_report_has_description CHECK (
        (reason = 'OPERATOR_REPORT') = (description IS NOT NULL));
