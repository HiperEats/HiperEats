package pt.ua.hipereats.adapters.out.telemetry;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.in.AcknowledgeUnlockUseCase;
import pt.ua.hipereats.application.port.in.RecordDeliveryOrderUseCase;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * Telemetry adapter: subscribes to the telemetry of every scooter on the MQTT broker and hands each
 * reading to {@link RecordTelemetryUseCase}, and to the acknowledgements of the unlock commands, handed
 * to {@link AcknowledgeUnlockUseCase} (HE-196), and to the delivery orders of the order generator, handed
 * to {@link RecordDeliveryOrderUseCase} (HE-215). Invalid messages are logged and dropped.
 *
 * <p>The backend starts even if the broker is down: it retries the connection every
 * {@code reconnect-interval}, and Paho reconnects by itself (waiting at most that interval) if the
 * connection drops later.
 */
@Component
@EnableConfigurationProperties(TelemetryProperties.class)
@ConditionalOnProperty(name = "hipereats.telemetry.enabled", havingValue = "true", matchIfMissing = true)
public class MqttTelemetrySubscriber implements SmartLifecycle {

    /** Telemetry of every scooter; "+" is the MQTT single-level wildcard. */
    static final String TOPIC = "hipereats/scooters/+/telemetry";

    /** Acknowledgements of the unlock commands of every scooter (HE-196, BR12). */
    static final String ACKS_TOPIC = "hipereats/scooters/+/acks";

    /** The delivery orders of the order generator, for every store (HE-215). */
    static final String ORDERS_TOPIC = "hipereats/orders";

    private static final String TOPIC_PREFIX = "hipereats/scooters/";
    private static final String TOPIC_SUFFIX = "/telemetry";
    private static final String ACKS_SUFFIX = "/acks";
    private static final int QOS = 0;
    /** An acknowledgement must not be lost: a lost one makes the platform resend the command. */
    private static final int ACKS_QOS = 1;
    /** An order must not be lost either; a duplicate is stored once. */
    private static final int ORDERS_QOS = 1;
    /** The return code of a refused topic in a SUBACK. */
    private static final int SUBSCRIPTION_REFUSED = 0x80;

    private static final Logger log = LoggerFactory.getLogger(MqttTelemetrySubscriber.class);

    private final TelemetryProperties properties;
    private final RecordTelemetryUseCase recordTelemetry;
    private final AcknowledgeUnlockUseCase acknowledgeUnlock;
    private final RecordDeliveryOrderUseCase recordOrder;
    private final Clock clock;
    /** The current run, or null when stopped. */
    private Session session;
    /** When the last message arrived from a scooter, or null before the first one (HE-486). */
    private volatile Instant lastMessageAt;

    public MqttTelemetrySubscriber(
            TelemetryProperties properties,
            RecordTelemetryUseCase recordTelemetry,
            AcknowledgeUnlockUseCase acknowledgeUnlock,
            RecordDeliveryOrderUseCase recordOrder) {
        this(properties, recordTelemetry, acknowledgeUnlock, recordOrder, Clock.systemUTC());
    }

    @Autowired
    public MqttTelemetrySubscriber(
            TelemetryProperties properties,
            RecordTelemetryUseCase recordTelemetry,
            AcknowledgeUnlockUseCase acknowledgeUnlock,
            RecordDeliveryOrderUseCase recordOrder,
            Clock clock) {
        this.properties = properties;
        this.recordTelemetry = recordTelemetry;
        this.acknowledgeUnlock = acknowledgeUnlock;
        this.recordOrder = recordOrder;
        this.clock = clock;
    }

    /** Can run again after {@link #stop()}: Spring stops and restarts the beans of a paused test context. */
    @Override
    public synchronized void start() {
        if (session == null) {
            session = new Session();
            session.open();
        }
    }

    /**
     * Converts one MQTT message and records it, or acknowledges the unlock command it answers; never
     * throws, so one bad message does not stop the stream. A message about another scooter than the one
     * in its topic is dropped.
     */
    void handle(String topic, byte[] payload) {
        if (ORDERS_TOPIC.equals(topic)) {
            handleOrder(payload);
            return;
        }
        if (topic.endsWith(ACKS_SUFFIX)) {
            handleAck(topic, payload);
            return;
        }
        try {
            TelemetryReading reading = TelemetryMessage.parse(payload).toReading();
            String topicCode = scooterCodeOf(topic);
            if (!reading.scooterCode().equals(topicCode)) {
                throw new IllegalArgumentException(
                        "scooterCode " + reading.scooterCode() + " does not match the topic");
            }
            lastMessageAt = clock.instant();
            recordTelemetry.record(reading);
        } catch (RuntimeException e) {
            log.warn(
                    "Invalid telemetry on {} dropped ({}): {}",
                    topic,
                    e.getMessage(),
                    new String(payload, StandardCharsets.UTF_8));
        }
    }

    private void handleOrder(byte[] payload) {
        try {
            recordOrder.record(DeliveryOrderMessage.parse(payload).toOrder());
        } catch (RuntimeException e) {
            log.warn(
                    "Invalid delivery order on {} dropped ({}): {}",
                    ORDERS_TOPIC,
                    e.getMessage(),
                    new String(payload, StandardCharsets.UTF_8));
        }
    }

    private void handleAck(String topic, byte[] payload) {
        try {
            UnlockAckMessage ack = UnlockAckMessage.parse(payload).validated();
            if (!ack.scooterCode().equals(scooterCodeOf(topic, ACKS_SUFFIX))) {
                throw new IllegalArgumentException("scooterCode " + ack.scooterCode() + " does not match the topic");
            }
            acknowledgeUnlock.acknowledge(ack.scooterCode(), ack.commandId());
        } catch (RuntimeException e) {
            log.warn(
                    "Invalid acknowledgement on {} dropped ({}): {}",
                    topic,
                    e.getMessage(),
                    new String(payload, StandardCharsets.UTF_8));
        }
    }

    /** "hipereats/scooters/AV-01/telemetry" gives "AV-01". */
    private static String scooterCodeOf(String topic) {
        return scooterCodeOf(topic, TOPIC_SUFFIX);
    }

    private static String scooterCodeOf(String topic, String suffix) {
        if (!topic.startsWith(TOPIC_PREFIX) || !topic.endsWith(suffix)) {
            throw new IllegalArgumentException("unexpected topic");
        }
        return topic.substring(TOPIC_PREFIX.length(), topic.length() - suffix.length());
    }

    @Override
    public synchronized void stop() {
        if (session != null) {
            session.close();
            session = null;
        }
    }

    @Override
    public synchronized boolean isRunning() {
        return session != null;
    }

    /** Whether the subscriber is connected and subscribed, so it receives telemetry. */
    public synchronized boolean isSubscribed() {
        return session != null && session.isSubscribed();
    }

    /** When the last message arrived from a scooter, if one has arrived since the backend started (HE-486). */
    public Optional<Instant> lastMessageAt() {
        return Optional.ofNullable(lastMessageAt);
    }

    /**
     * One run, from {@link #start()} to {@link #stop()}. Each run has its own client and connector, so
     * an attempt that is still under way when the run ends cannot interfere with the next one.
     */
    private final class Session implements MqttCallbackExtended {

        // Daemon: an attempt under way must not delay the end of the process.
        private final ScheduledThreadPoolExecutor connector = new ScheduledThreadPoolExecutor(
                1, Thread.ofPlatform().name("telemetry-connector").daemon().factory());
        private volatile MqttClient client;
        private volatile boolean closed;
        private volatile boolean subscribed;

        void open() {
            connector.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
            connector.execute(this::connect);
        }

        /** Does not wait for an attempt under way: {@link #connect()} closes its client when it ends. */
        void close() {
            closed = true;
            connector.shutdown();
            closeQuietly(client);
        }

        boolean isSubscribed() {
            return subscribed && client.isConnected();
        }

        private void connect() {
            MqttClient newClient = null;
            try {
                String clientId = properties.clientId() + "-"
                        + UUID.randomUUID().toString().substring(0, 8);
                newClient = new MqttClient(properties.brokerUrl(), clientId, new MemoryPersistence());
                client = newClient;
                newClient.setCallback(this);
                MqttConnectOptions options = new MqttConnectOptions();
                options.setAutomaticReconnect(true);
                options.setMaxReconnectDelay(properties.maxReconnectDelayMillis());
                options.setCleanSession(true);
                newClient.connect(options);
                if (closed) {
                    // close() ran while connecting.
                    closeQuietly(newClient);
                }
            } catch (MqttException e) {
                closeQuietly(newClient);
                if (!closed) {
                    log.warn(
                            "Telemetry broker {} unreachable ({}), retrying in {}",
                            properties.brokerUrl(),
                            e.getMessage(),
                            properties.reconnectInterval());
                    retryLater(this::connect);
                }
            } catch (RuntimeException e) {
                // Not expected (the URL is validated at startup), but never fail silently on the executor.
                closeQuietly(newClient);
                log.error("Telemetry subscriber could not start, retrying in {}", properties.reconnectInterval(), e);
                retryLater(this::connect);
            }
        }

        /** Called on every (re)connection: the clean session loses the subscription. */
        private void subscribe() {
            if (closed || !client.isConnected()) {
                return;
            }
            try {
                // One SUBSCRIBE for all, so that "subscribed" means the acknowledgements and orders arrive too.
                int[] granted = client.subscribeWithResponse(
                                new String[] {TOPIC, ACKS_TOPIC, ORDERS_TOPIC}, new int[] {QOS, ACKS_QOS, ORDERS_QOS})
                        .getGrantedQos();
                // Paho reports a refusal by itself only for a single topic: check each one here.
                for (int qos : granted) {
                    if (qos == SUBSCRIPTION_REFUSED) {
                        throw new MqttException(MqttException.REASON_CODE_SUBSCRIBE_FAILED);
                    }
                }
                subscribed = true;
                log.info(
                        "Connected to {}, subscribed to {}, {} and {}",
                        client.getServerURI(),
                        TOPIC,
                        ACKS_TOPIC,
                        ORDERS_TOPIC);
            } catch (MqttException e) {
                if (!closed) {
                    // Connected but not subscribed would mean no telemetry at all: keep trying.
                    log.error(
                            "Could not subscribe to {}, {} and {}, retrying in {}",
                            TOPIC,
                            ACKS_TOPIC,
                            ORDERS_TOPIC,
                            properties.reconnectInterval(),
                            e);
                    retryLater(this::subscribe);
                }
            }
        }

        private void retryLater(Runnable task) {
            try {
                connector.schedule(task, properties.reconnectInterval().toMillis(), TimeUnit.MILLISECONDS);
            } catch (RejectedExecutionException stopped) {
                // close() was called meanwhile: no more attempts.
            }
        }

        @Override
        public void connectComplete(boolean reconnect, String serverUri) {
            subscribe();
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            handle(topic, message.getPayload());
        }

        @Override
        public void connectionLost(Throwable cause) {
            subscribed = false;
            log.warn("Connection to the telemetry broker lost, reconnecting: {}", cause.getMessage());
        }

        @Override
        public void deliveryComplete(IMqttDeliveryToken token) {
            // The backend does not publish on this client.
        }

        private static void closeQuietly(MqttClient mqtt) {
            if (mqtt == null) {
                return;
            }
            try {
                if (mqtt.isConnected()) {
                    mqtt.disconnect();
                } else {
                    // Paho refuses to close a client that is still (re)connecting: end that attempt first.
                    mqtt.disconnectForcibly(0, 0, false);
                }
                mqtt.close();
            } catch (MqttException e) {
                log.debug("Error closing the MQTT client", e);
            }
        }
    }
}
