package pt.ua.hipereats.adapters.out.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@Requirement("HE-32")
class ScooterCommandMessageTest {

    @Test
    @DisplayName("BR12: the unlock command follows the contract of the simulator")
    void whenUnlockIsSerialized_thenItHasTheIdTheTypeAndTheTimeInMilliseconds() {
        ScooterCommandMessage command =
                ScooterCommandMessage.unlock("c0ffee-1", Instant.parse("2026-11-25T19:40:00.123456Z"));

        assertThat(new String(command.toJson(), StandardCharsets.UTF_8))
                .isEqualTo("{\"commandId\":\"c0ffee-1\",\"type\":\"UNLOCK\",\"sentAt\":\"2026-11-25T19:40:00.123Z\"}");
    }

    @Test
    void whenTheTopicIsBuilt_thenItIsTheCommandsTopicOfTheScooter() {
        assertThat(ScooterCommandMessage.topicOf("AV-01")).isEqualTo("hipereats/scooters/AV-01/commands");
    }
}
