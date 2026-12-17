package pt.ua.hipereats.adapters.out.telemetry;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * The acknowledgement of an unlock command, as it arrives on {@code hipereats/scooters/{scooterCode}/acks}
 * (BR12, HE-196, simulator/README.md): {@code commandId}, {@code scooterCode}, {@code type} and
 * {@code acknowledgedAt}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
record UnlockAckMessage(String commandId, String scooterCode, String type, String acknowledgedAt) {

    private static final JsonMapper STRICT_JSON = JsonMapper.builder()
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .build();

    /**
     * Reads one MQTT payload.
     *
     * @throws tools.jackson.core.JacksonException if it is not valid JSON or a field has the wrong type
     */
    static UnlockAckMessage parse(byte[] payload) {
        return STRICT_JSON.readValue(payload, UnlockAckMessage.class);
    }

    /**
     * Checks the message before it acknowledges anything.
     *
     * @throws IllegalArgumentException if the id or the scooter is missing, or the type is not UNLOCK
     */
    UnlockAckMessage validated() {
        if (commandId == null || commandId.isBlank() || scooterCode == null) {
            throw new IllegalArgumentException("acknowledgement without commandId or scooterCode");
        }
        if (!"UNLOCK".equals(type)) {
            throw new IllegalArgumentException("acknowledgement of an unknown command type: " + type);
        }
        return this;
    }
}
