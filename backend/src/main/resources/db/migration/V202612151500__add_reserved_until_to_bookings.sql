-- HE-483: a reservation keeps the end it was given when it was made (BR5), so that a change of the
-- validity of the rules of use never moves it. Null for a use started right away and for a reservation made
-- before this column: those are judged by their time and the validity in effect then.
ALTER TABLE bookings ADD COLUMN reserved_until TIMESTAMPTZ;
