-- The history that the usage report of other-slos.js has to count (HE-862): for each of the 30 days before
-- today, each load test courier had a shift of 8 hours, with a use of 30 minutes every 2 hours of the
-- scooter with their own number: 6000 ended uses. Runs after reset.sql, which also deletes it.

WITH past AS (
    INSERT INTO shifts (courier_id, starts_at, ends_at)
    SELECT id, day + interval '8 hours', day + interval '16 hours'
    FROM user_accounts
    CROSS JOIN LATERAL (
        SELECT date_trunc('day', now()) - n * interval '1 day' AS day FROM generate_series(1, 30) AS n
    ) AS days
    WHERE email IN (SELECT email FROM load_couriers)
    RETURNING id, courier_id, starts_at
)
INSERT INTO bookings (courier_id, scooter_code, status, delivery_address, delivery_distance_km, shift_id,
                      started_at, ended_at, overtime_charge)
SELECT past.courier_id, 'LT-' || substring(email FROM 13 FOR 2), 'ENDED', 'Load test street', 1.5, past.id,
       starts_at + n * interval '2 hours', starts_at + n * interval '2 hours' + interval '30 minutes', 0
FROM past
JOIN user_accounts ON user_accounts.id = past.courier_id
CROSS JOIN generate_series(0, 3) AS n;
