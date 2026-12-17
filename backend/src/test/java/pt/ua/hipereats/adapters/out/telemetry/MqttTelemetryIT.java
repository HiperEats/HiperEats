package pt.ua.hipereats.adapters.out.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import javax.sql.DataSource;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.adapters.out.persistence.InMemoryTelemetryRepository;
import pt.ua.hipereats.application.BackgroundFaultReporter;
import pt.ua.hipereats.application.TelemetryService;
import pt.ua.hipereats.application.port.in.AcknowledgeUnlockUseCase;
import pt.ua.hipereats.application.port.in.RecordDeliveryOrderUseCase;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.application.port.in.ReportFaultUseCase;
import pt.ua.hipereats.application.port.in.ScooterTelemetryQuery;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.UseDistanceRepository;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * Runs the backend against a real Mosquitto broker (Testcontainers) and publishes telemetry as the
 * simulator does, then checks the scooter state through the query port.
 *
 * <p>The subscriber is created here and not by Spring, so this test shares the one application
 * context of {@link IntegrationTest}, where telemetry is off.
 * {@link MqttTelemetrySubscriberConfigurationTest} covers its configuration in Spring.
 */
@Testcontainers
@IntegrationTest
class MqttTelemetryIT {

    private static final long TIMEOUT_MS = 10_000;

    @Container
    static final GenericContainer<?> MOSQUITTO = new GenericContainer<>("eclipse-mosquitto:2")
            .withExposedPorts(1883)
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("mosquitto.conf"), "/mosquitto/config/mosquitto.conf");

    private static String brokerUrl() {
        return "tcp://" + MOSQUITTO.getHost() + ":" + MOSQUITTO.getMappedPort(1883);
    }

    @Autowired
    private ScooterTelemetryQuery telemetry;

    @Autowired
    private RecordTelemetryUseCase recordTelemetry;

    @Autowired
    private AcknowledgeUnlockUseCase acknowledgeUnlock;

    @Autowired
    private RecordDeliveryOrderUseCase recordOrder;

    @Autowired
    private ReportFaultUseCase reportFault;

    @Autowired
    private BookingRepository bookings;

    @Autowired
    private UseDistanceRepository distances;

    @Autowired
    private DataSource dataSource;

    private MqttTelemetrySubscriber subscriber;

    /** A test client that plays the simulator. */
    private MqttClient simulator;

    @BeforeEach
    void connect() throws Exception {
        subscriber = new MqttTelemetrySubscriber(
                new TelemetryProperties(true, brokerUrl(), "test-backend", Duration.ofSeconds(1)),
                recordTelemetry,
                acknowledgeUnlock,
                recordOrder);
        subscriber.start();
        simulator = new MqttClient(brokerUrl(), "test-simulator-" + UUID.randomUUID(), new MemoryPersistence());
        simulator.connect();
        // The subscriber connects in the background: wait until it is subscribed before publishing,
        // or a QoS 0 message sent in between would be lost.
        waitUntil(subscriber::isSubscribed);
    }

    @AfterEach
    void disconnect() throws MqttException {
        subscriber.stop();
        simulator.disconnect();
        simulator.close();
    }

    private void publish(String scooterCode, String payload) throws MqttException {
        simulator.publish(
                "hipereats/scooters/" + scooterCode + "/telemetry",
                new MqttMessage(payload.getBytes(StandardCharsets.UTF_8)));
    }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + TIMEOUT_MS;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertThat(condition.getAsBoolean())
                .as("condition met within %d ms", TIMEOUT_MS)
                .isTrue();
    }

    @Test
    void whenSimulatorPublishesTelemetry_thenScooterStateIsUpdated() throws Exception {
        publish("AV-01", """
                {"scooterCode":"AV-01","timestamp":"2026-11-25T19:40:05Z","batteryPercent":76,
                 "latitude":40.6405,"longitude":-8.6538,"locked":false,"fault":null}
                """);

        waitUntil(() -> telemetry.latestFor("AV-01").isPresent());
        TelemetryReading reading = telemetry.latestFor("AV-01").orElseThrow();
        assertThat(reading.batteryPercent()).isEqualTo(76);
        assertThat(reading.locked()).isFalse();
        assertThat(reading.latitude()).isEqualTo(40.6405);
    }

    @Test
    @Requirement("HE-215")
    void whenTheGeneratorPublishesAnOrder_thenItIsStoredWithTheDistanceFromItsStore() throws Exception {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        Long storeId = jdbc.queryForObject(
                "INSERT INTO stores (name, fleet_capacity, latitude, longitude)"
                        + " VALUES ('Order store', 10, 40.6405, -8.6538) RETURNING id",
                Long.class);
        jdbc.update(
                "INSERT INTO scooters (code, type, state, store_id) VALUES ('OR-01', 'STANDARD', 'AVAILABLE', ?)",
                storeId);
        String orderId = "it-" + UUID.randomUUID();
        // 0.009 degrees of latitude north of the store: 1.0007 km.
        String order = """
                {"orderId":"%s","storeCode":"OR","deliveryAddress":"Rua Direita 10, Aveiro",
                 "latitude":40.6495,"longitude":-8.6538,"createdAt":"2026-12-18T12:00:00.000Z"}
                """.formatted(orderId);
        MqttMessage message = new MqttMessage(order.getBytes(StandardCharsets.UTF_8));
        message.setQos(1);
        simulator.publish("hipereats/orders", message);
        // MQTT QoS 1 may deliver it twice: it is stored once.
        simulator.publish("hipereats/orders", message);

        String count = "SELECT count(*) FROM delivery_orders WHERE external_id = ?";
        waitUntil(() -> jdbc.queryForObject(count, Integer.class, orderId) > 0);
        Thread.sleep(300);
        assertThat(jdbc.queryForObject(count, Integer.class, orderId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                        "SELECT distance_km FROM delivery_orders WHERE external_id = ?", BigDecimal.class, orderId))
                .isEqualByComparingTo("1.00");
        assertThat(jdbc.queryForObject(
                        "SELECT store_id FROM delivery_orders WHERE external_id = ?", Long.class, orderId))
                .isEqualTo(storeId);
    }

    @Test
    void whenInvalidMessageArrives_thenItIsDroppedAndTheStreamGoesOn() throws Exception {
        publish("AV-02", "this is not json");
        publish("AV-02", """
                {"scooterCode":"AV-02","timestamp":"2026-11-25T19:40:05Z","batteryPercent":150,
                 "latitude":40.6405,"longitude":-8.6538,"locked":true,"fault":null}
                """);
        publish("AV-02", """
                {"scooterCode":"AV-02","timestamp":"2026-11-25T19:40:10Z","batteryPercent":42,
                 "latitude":40.6405,"longitude":-8.6538,"locked":true,"fault":null}
                """);

        waitUntil(() -> telemetry.latestFor("AV-02").isPresent());
        Optional<TelemetryReading> reading = telemetry.latestFor("AV-02");
        assertThat(reading).get().extracting(TelemetryReading::batteryPercent).isEqualTo(42);
    }

    @Test
    @Requirement("HE-197")
    void whenTheFaultOfAScooterWaitsForTheDatabase_thenTheTelemetryOfTheOthersDoesNot() throws Exception {
        FleetTestData data = new FleetTestData(dataSource);
        String faulty = data.addScooter(data.createStore(50), ScooterState.AVAILABLE);
        String other = FleetTestData.uniqueCode();
        BackgroundFaultReporter reporter = new BackgroundFaultReporter(reportFault);
        TelemetryService service = new TelemetryService(
                new InMemoryTelemetryRepository(),
                bookings,
                distances,
                reporter,
                (code, battery, readAt) -> {},
                Clock.systemUTC(),
                Duration.ofSeconds(30));
        subscriber.stop();
        subscriber = new MqttTelemetrySubscriber(
                new TelemetryProperties(true, brokerUrl(), "test-backend", Duration.ofSeconds(1)),
                service,
                acknowledgeUnlock,
                recordOrder);
        subscriber.start();
        waitUntil(subscriber::isSubscribed);

        try (Connection connection = dataSource.getConnection();
                PreparedStatement lock =
                        connection.prepareStatement("SELECT id FROM scooters WHERE code = ? FOR UPDATE")) {
            connection.setAutoCommit(false);
            lock.setString(1, faulty);
            lock.executeQuery();

            publish(faulty, reading(faulty, "\"BRAKE_FAULT\""));
            publish(other, reading(other, "null"));

            // The fault waits up to 3 s for the scooter (its lock timeout).
            long deadline = System.nanoTime() + Duration.ofMillis(1500).toNanos();
            while (service.latestFor(other).isEmpty() && System.nanoTime() < deadline) {
                Thread.sleep(20);
            }
            assertThat(service.latestFor(other)).isPresent();
            connection.rollback();
        }
        waitUntil(() -> data.stateOf(faulty) == ScooterState.MAINTENANCE);
        reporter.stop();
    }

    private static String reading(String scooterCode, String fault) {
        return """
                {"scooterCode":"%s","timestamp":"2026-11-25T19:40:05Z","batteryPercent":76,
                 "latitude":40.6405,"longitude":-8.6538,"locked":true,"fault":%s}
                """.formatted(scooterCode, fault);
    }
}
