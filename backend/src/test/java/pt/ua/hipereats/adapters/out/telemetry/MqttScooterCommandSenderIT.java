package pt.ua.hipereats.adapters.out.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/** The unlock command reaches the scooter through a real Mosquitto broker (HE-32, BR12). */
@Testcontainers
@Requirement("HE-32")
class MqttScooterCommandSenderIT {

    @Container
    static final GenericContainer<?> MOSQUITTO = new GenericContainer<>("eclipse-mosquitto:2")
            .withExposedPorts(1883)
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("mosquitto.conf"), "/mosquitto/config/mosquitto.conf");

    private record Received(String topic, MqttMessage message) {}

    private final BlockingQueue<Received> received = new LinkedBlockingQueue<>();
    private MqttClient simulator;
    private MqttScooterCommandSender sender;

    private static String brokerUrl() {
        return "tcp://" + MOSQUITTO.getHost() + ":" + MOSQUITTO.getMappedPort(1883);
    }

    @BeforeEach
    void connect() throws Exception {
        simulator = new MqttClient(brokerUrl(), "test-simulator-" + UUID.randomUUID(), new MemoryPersistence());
        simulator.connect();
        simulator.subscribe(
                "hipereats/scooters/+/commands", 1, (topic, message) -> received.add(new Received(topic, message)));
        sender = new MqttScooterCommandSender(
                new TelemetryProperties(true, brokerUrl(), "test-backend", Duration.ofSeconds(1)),
                Clock.fixed(Instant.parse("2026-12-07T19:40:00Z"), ZoneOffset.UTC));
    }

    @AfterEach
    void disconnect() throws Exception {
        sender.close();
        simulator.disconnect();
        simulator.close();
    }

    @Test
    @DisplayName("BR12: the unlock command is published on the scooter's commands topic with QoS 1")
    void whenAUseStarts_thenTheScooterReceivesTheUnlockCommand() throws Exception {
        sender.unlock("AV-01", "cmd-1", Instant.parse("2026-12-07T19:40:00Z"));

        Received command = received.poll(10, TimeUnit.SECONDS);
        assertThat(command).isNotNull();
        assertThat(command.topic()).isEqualTo("hipereats/scooters/AV-01/commands");
        assertThat(command.message().getQos()).isEqualTo(1);
        assertThat(new String(command.message().getPayload(), StandardCharsets.UTF_8))
                .contains("\"type\":\"UNLOCK\"", "\"sentAt\":\"2026-12-07T19:40:00Z\"", "\"commandId\":\"");
    }

    @Test
    void whenTwoCommandsAreSent_thenEachCarriesItsOwnGivenId() throws Exception {
        sender.unlock("AV-01", "cmd-1", Instant.parse("2026-12-07T19:40:00Z"));
        sender.unlock("AV-02", "cmd-2", Instant.parse("2026-12-07T19:40:00Z"));

        String first = new String(received.poll(10, TimeUnit.SECONDS).message().getPayload(), StandardCharsets.UTF_8);
        String second = new String(received.poll(10, TimeUnit.SECONDS).message().getPayload(), StandardCharsets.UTF_8);
        assertThat(first.substring(0, first.indexOf("\"type\"")))
                .isNotEqualTo(second.substring(0, second.indexOf("\"type\"")));
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: the command is published with the id and the time it was given, so a resend keeps its id")
    void whenACommandIsSent_thenItCarriesItsGivenIdAndTime() throws Exception {
        sender.unlock("AV-01", "c0ffee-1", Instant.parse("2026-12-07T19:40:10Z"));

        Received command = received.poll(10, TimeUnit.SECONDS);
        assertThat(command).isNotNull();
        assertThat(new String(command.message().getPayload(), StandardCharsets.UTF_8))
                .contains("\"commandId\":\"c0ffee-1\"", "\"sentAt\":\"2026-12-07T19:40:10Z\"");
    }
}
