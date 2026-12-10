-- A courier cancels a reservation while it is valid (HE-38, BR5): its scooter is available again at
-- once, and the booking is kept with status CANCELLED.
-- Keeps all the statuses: EXPIRED (HE-33) and ENDED (HE-34) replace this same constraint too,
-- whichever migration runs last.
ALTER TABLE bookings DROP CONSTRAINT bookings_status_check;
ALTER TABLE bookings ADD CONSTRAINT bookings_status_check
    CHECK (status IN ('RESERVED', 'IN_USE', 'EXPIRED', 'ENDED', 'CANCELLED'));
