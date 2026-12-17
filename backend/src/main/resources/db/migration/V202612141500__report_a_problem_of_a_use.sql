-- HE-201, BR8: the problem a courier reports with the scooter of their use, as they wrote it. It is
-- handled when the use ends, so it is stored here, like the fault of the scooter (HE-197).
ALTER TABLE bookings ADD COLUMN problem VARCHAR(500);

-- When the use ends, the scooter goes to maintenance with a ticket that keeps what the courier wrote.
ALTER TABLE maintenance_tickets
    DROP CONSTRAINT maintenance_tickets_reason_check,
    ADD CONSTRAINT maintenance_tickets_reason_check
        CHECK (reason IN ('LOW_BATTERY', 'FAULT', 'OPERATOR_REPORT', 'COURIER_REPORT')),
    DROP CONSTRAINT maintenance_tickets_operator_report_has_description,
    ADD CONSTRAINT maintenance_tickets_report_has_description CHECK (
        (reason IN ('OPERATOR_REPORT', 'COURIER_REPORT')) = (description IS NOT NULL));
