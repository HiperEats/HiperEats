-- A reservation that is not used within its validity expires (HE-33, BR5): its scooter is available
-- again, and the booking is kept with status EXPIRED.
ALTER TABLE bookings DROP CONSTRAINT bookings_status_check;
ALTER TABLE bookings ADD CONSTRAINT bookings_status_check CHECK (status IN ('RESERVED', 'IN_USE', 'EXPIRED'));
