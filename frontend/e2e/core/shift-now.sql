-- A shift for the courier of the end-to-end tests (HE-476) that covers the whole of today in Lisbon,
-- so that the tests can start a use whenever they run (BR3): the demo shifts are 11:00-15:00 and
-- 18:00-22:00. Only for the E2E stack, run after the backend has started (db/demo has created the
-- courier). Running it again changes nothing.
INSERT INTO shifts (courier_id, starts_at, ends_at)
SELECT id,
       (now() AT TIME ZONE 'Europe/Lisbon')::date AT TIME ZONE 'Europe/Lisbon',
       ((now() AT TIME ZONE 'Europe/Lisbon')::date + 1) AT TIME ZONE 'Europe/Lisbon'
FROM user_accounts
WHERE email = 'courier1.aveiro@demo.hipereats.test'
ON CONFLICT (courier_id, starts_at) DO NOTHING;
