-- BR8: when the battery of a use first reached the low-battery alert level (HE-199). The courier is
-- alerted once per use, so the time of the first alert is kept; null while there was none.
ALTER TABLE bookings ADD COLUMN low_battery_at TIMESTAMPTZ;
