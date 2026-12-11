-- BR9: the SLA deadline of a maintenance ticket (HE-200). The backend computes it for new tickets.
ALTER TABLE maintenance_tickets ADD COLUMN due_at TIMESTAMPTZ;

-- The tickets opened before it get theirs, with the values of BR9 when this migration was written: peaks
-- 11:30-14:30 and 19:00-22:00 in Lisbon; 2 h at peak; off-peak 8 h, or 2 h after the next peak starts
-- if that is earlier (never after 22:00: the next peak is more than 8 h away).
UPDATE maintenance_tickets AS ticket
SET due_at = CASE
        WHEN lisbon.time >= '11:30' AND lisbon.time < '14:30' THEN opened_at + INTERVAL '2 hours'
        WHEN lisbon.time >= '19:00' AND lisbon.time < '22:00' THEN opened_at + INTERVAL '2 hours'
        WHEN lisbon.time < '11:30' THEN LEAST(
            opened_at + INTERVAL '8 hours',
            (lisbon.day + TIME '11:30') AT TIME ZONE 'Europe/Lisbon' + INTERVAL '2 hours')
        WHEN lisbon.time < '19:00' THEN LEAST(
            opened_at + INTERVAL '8 hours',
            (lisbon.day + TIME '19:00') AT TIME ZONE 'Europe/Lisbon' + INTERVAL '2 hours')
        ELSE opened_at + INTERVAL '8 hours'
    END
FROM (
    SELECT id,
           (opened_at AT TIME ZONE 'Europe/Lisbon')::date AS day,
           (opened_at AT TIME ZONE 'Europe/Lisbon')::time AS time
    FROM maintenance_tickets
) AS lisbon
WHERE lisbon.id = ticket.id;

ALTER TABLE maintenance_tickets ALTER COLUMN due_at SET NOT NULL;
