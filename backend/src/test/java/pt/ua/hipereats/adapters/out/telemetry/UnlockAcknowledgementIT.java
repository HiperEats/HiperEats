package pt.ua.hipereats.adapters.out.telemetry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import pt.ua.hipereats.InMemoryUnlockCommands;
import pt.ua.hipereats.TestClock;
import pt.ua.hipereats.application.UnlockCommandService;
import pt.ua.hipereats.application.port.in.RecordDeliveryOrderUseCase;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase.Result;
import pt.ua.hipereats.domain.fleet.UnlockCommand;
import pt.ua.hipereats.domain.fleet.UnlockCommandStatus;
import pt.ua.hipereats.domain.fleet.UnlockRetryRule;

/**
 * The unlock command and its acknowledgement through a real Mosquitto broker (HE-196, BR12): the
 * backend's sender and subscriber on one side, a test client that answers as the simulator on the other.
 * The first command is lost on the way back (no acknowledgement), so the backend resends it with the same
 * id, and the acknowledgement of the resend settles it.
 */
@Testcontainers
class UnlockAcknowledgementIT {

    private static final Pattern COMMAND_ID = Pattern.compile("\"commandId\":\"([^\"]+)\"");

    @Container
    static final GenericContainer<?> MOSQUITTO = new GenericContainer<>("eclipse-mosquitto:2")
            .withExposedPorts(1883)
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("mosquitto.conf"), "/mosquitto/config/mosquitto.conf");

    private final TestClock clock = new TestClock();
    private final InMemoryUnlockCommands commands = new InMemoryUnlockCommands();
    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
    private MqttScooterCommandSender sender;
    private MqttTelemetrySubscriber subscriber;
    private MqttClient simulator;
    private UnlockCommandService service;

    private static String brokerUrl() {
        return "tcp://" + MOSQUITTO.getHost() + ":" + MOSQUITTO.getMappedPort(1883);
    }

    @BeforeEach
    void connect() throws Exception {
        clock.advance(Duration.ZERO);
        TelemetryProperties properties =
                new TelemetryProperties(true, brokerUrl(), "test-backend", Duration.ofSeconds(1));
        sender = new MqttScooterCommandSender(properties, clock);
        service = new UnlockCommandService(commands, sender, new UnlockRetryRule(Duration.ofSeconds(10), 3), clock);
        subscriber = new MqttTelemetrySubscriber(
                properties, reading -> Result.RECORDED, service, order -> RecordDeliveryOrderUseCase.Result.RECORDED);
        subscriber.start();
        simulator = new MqttClient(brokerUrl(), "test-simulator-" + UUID.randomUUID(), new MemoryPersistence());
        simulator.connect();
        simulator.subscribe(
                "hipereats/scooters/+/commands",
                1,
                (topic, message) -> received.add(new String(message.getPayload(), StandardCharsets.UTF_8)));
        await().atMost(Duration.ofSeconds(10)).until(subscriber::isSubscribed);
    }

    @AfterEach
    void disconnect() throws Exception {
        subscriber.stop();
        sender.close();
        simulator.disconnect();
        simulator.close();
    }

    private static String idOf(String command) {
        Matcher matcher = COMMAND_ID.matcher(command);
        assertThat(matcher.find()).as("the command has an id: %s", command).isTrue();
        return matcher.group(1);
    }

    private void acknowledge(String scooterCode, String commandId) throws Exception {
        MqttMessage ack = new MqttMessage(("{\"commandId\":\"" + commandId + "\",\"scooterCode\":\"" + scooterCode
                        + "\",\"type\":\"UNLOCK\",\"acknowledgedAt\":\"2026-12-14T12:00:10.250Z\"}")
                .getBytes(StandardCharsets.UTF_8));
        ack.setQos(1);
        simulator.publish("hipereats/scooters/" + scooterCode + "/acks", ack);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName(
            "BR12: a command with no acknowledgement is resent with the same id, and its acknowledgement settles it")
    void whenTheFirstCommandGetsNoAcknowledgement_thenTheResendIsAcknowledged() throws Exception {
        service.unlock("AV-01");
        String first = received.poll(10, TimeUnit.SECONDS);
        assertThat(first).as("the first command reached the scooter").isNotNull();
        String id = idOf(first);

        clock.advance(Duration.ofSeconds(10));
        service.resendDue();
        String second = received.poll(10, TimeUnit.SECONDS);
        assertThat(second).as("the command was resent").isNotNull();
        assertThat(idOf(second)).isEqualTo(id);

        acknowledge("AV-01", id);

        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(commands.find("AV-01", id))
                        .get()
                        .extracting(UnlockCommand::status)
                        .isEqualTo(UnlockCommandStatus.ACKNOWLEDGED));
        clock.advance(Duration.ofSeconds(10));
        service.resendDue();
        assertThat(received.poll(1, TimeUnit.SECONDS)).as("no third attempt").isNull();
    }
}
