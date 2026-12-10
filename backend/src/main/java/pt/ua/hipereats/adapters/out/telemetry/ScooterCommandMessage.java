package pt.ua.hipereats.adapters.out.telemetry;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import tools.jackson.databind.json.JsonMapper;

/**
 * A command from the platform to a scooter, as published on {@code hipereats/scooters/{code}/commands}
 * (simulator/README.md): {@code {"commandId":"...","type":"UNLOCK","sentAt":"2026-11-25T19:40:00.000Z"}}.
 *
 * @param commandId identifies the command per scooter; a resend keeps the same id
 */
record ScooterCommandMessage(String commandId, String type, String sentAt) {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    static ScooterCommandMessage unlock(String commandId, Instant sentAt) {
        return new ScooterCommandMessage(
                commandId, "UNLOCK", sentAt.truncatedTo(ChronoUnit.MILLIS).toString());
    }

    static String topicOf(String scooterCode) {
        return "hipereats/scooters/" + scooterCode + "/commands";
    }

    byte[] toJson() {
        return JSON.writeValueAsString(this).getBytes(StandardCharsets.UTF_8);
    }
}
