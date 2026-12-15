-- HE-483: the rules of use the chain manager changes, the same for every store: the reservation validity
-- (BR5) and the low-battery alert level (BR8). Every change is a new row, so that a reservation keeps the
-- validity in effect when it was made. Until the first change there are no rows and the configured defaults apply.
CREATE TABLE rules_of_use (
    id                              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reservation_validity_minutes    INTEGER     NOT NULL,
    low_battery_alert_level_percent INTEGER     NOT NULL,
    changed_at                      TIMESTAMPTZ NOT NULL,
    CONSTRAINT rules_of_use_validity_range CHECK (reservation_validity_minutes BETWEEN 1 AND 60),
    CONSTRAINT rules_of_use_alert_level_range CHECK (low_battery_alert_level_percent BETWEEN 1 AND 99)
);

CREATE INDEX rules_of_use_changed_at_idx ON rules_of_use (changed_at DESC, id DESC);
