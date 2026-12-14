-- The unlock commands sent to the scooters (HE-196, BR12). A command waits for the scooter's
-- acknowledgement (PENDING); with none in time it is sent again with the same id, up to the attempts of
-- the configuration, and then stays UNACKNOWLEDGED for the operator (HE-63, who sees its store through the
-- scooter). An acknowledgement, even a late one, makes it ACKNOWLEDGED for good.
CREATE TABLE unlock_commands (
    scooter_code  VARCHAR(32) NOT NULL REFERENCES scooters (code),
    command_id    VARCHAR(64) NOT NULL,
    first_sent_at TIMESTAMPTZ NOT NULL,
    last_sent_at  TIMESTAMPTZ NOT NULL,
    attempts      INTEGER     NOT NULL CHECK (attempts >= 1),
    status        VARCHAR(15) NOT NULL CHECK (status IN ('PENDING', 'ACKNOWLEDGED', 'UNACKNOWLEDGED')),
    PRIMARY KEY (scooter_code, command_id),
    CONSTRAINT unlock_commands_last_after_first CHECK (last_sent_at >= first_sent_at)
);

CREATE INDEX unlock_commands_status_idx ON unlock_commands (status);
