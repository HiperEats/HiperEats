-- Demo data of the shifts (HE-214). A Flyway callback: it runs after every migration where db/demo
-- is one of Flyway's locations (Docker Compose), so the 60 days move forward with the date and the
-- couriers created since the last start get their shifts too. Existing shifts are kept.
--
-- Every courier gets two shifts a day, 11:00-15:00 and 18:00-22:00 in Europe/Lisbon, for 60 days from
-- ${demoFirstDay} (spring.flyway.placeholders.demoFirstDay: today in Lisbon). The times are built in
-- Lisbon, whatever the time zone of the database session.

INSERT INTO shifts (courier_id, starts_at, ends_at)
SELECT courier.id,
       ((${demoFirstDay} + days.n) + shift.start_time) AT TIME ZONE 'Europe/Lisbon',
       ((${demoFirstDay} + days.n) + shift.start_time + interval '4 hours') AT TIME ZONE 'Europe/Lisbon'
FROM user_accounts AS courier
CROSS JOIN generate_series(0, 59) AS days (n)
CROSS JOIN (VALUES (time '11:00'), (time '18:00')) AS shift (start_time)
WHERE courier.role = 'COURIER'
ON CONFLICT (courier_id, starts_at) DO NOTHING;
