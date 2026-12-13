-- BR8: the latest fault a scooter reported during a use (HE-197). It is handled when the use ends
-- (HE-34), so it is stored here and not only in memory, where a restart of the backend would lose it.
ALTER TABLE bookings ADD COLUMN fault_code TEXT;
