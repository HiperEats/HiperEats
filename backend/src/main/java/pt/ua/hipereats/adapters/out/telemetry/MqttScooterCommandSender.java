package pt.ua.hipereats.adapters.out.telemetry;

import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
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
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.ScooterCommandSender;

/**
 * Publishes the commands to the scooters on the MQTT broker of the telemetry, with QoS 1 (BR12,
 * simulator/README.md).
 *
 * <p>{@link #unlock} only queues the command and returns at once: a background thread connects (on
 * the first command, and again after the connection drops) and publishes, so a request that starts a
 * use never waits for the broker. A command that cannot be published is sent again with the
 * <strong>same</strong> {@code commandId}, waiting twice as long each time from {@code retryDelay}
 * (capped at the reconnect interval of the telemetry), up to {@link #MAX_ATTEMPTS} attempts; then it
 * is logged as lost. These retries only get the message to the broker: they are not the attempts of
 * BR12. Resending a command that the scooter did not acknowledge is {@code UnlockCommandService}'s
 * (HE-196), which passes the same id again.
 */
@Component
@Primary // the only sender while telemetry is on; LoggingScooterCommandSender exists only while it is off
@EnableConfigurationProperties(TelemetryProperties.class)
@ConditionalOnProperty(name = "hipereats.telemetry.enabled", havingValue = "true", matchIfMissing = true)
public class MqttScooterCommandSender implements ScooterCommandSender {

    static final int QOS = 1;
    static final int MAX_ATTEMPTS = 10;
    private static final Logger log = LoggerFactory.getLogger(MqttScooterCommandSender.class);

    /** Publishes one message; the broker connection in production, a fake in the tests. */
    @FunctionalInterface
    interface Publisher {
        void publish(String topic, byte[] payload) throws MqttException;
    }

    private final Clock clock;
    private final Publisher publisher;
    private final Duration retryDelay;
    private final Duration maxRetryDelay;
    private final ScheduledExecutorService worker = new ScheduledThreadPoolExecutor(
            1, Thread.ofPlatform().name("scooter-commands").daemon().factory());
    private final BrokerConnection connection;

    @Autowired
    public MqttScooterCommandSender(TelemetryProperties properties, Clock clock) {
        this.connection = new BrokerConnection(properties);
        this.clock = clock;
        this.publisher = connection::publish;
        this.retryDelay = Duration.ofSeconds(1);
        this.maxRetryDelay = properties.reconnectInterval();
    }

    /** For the tests: publishes through {@code publisher}, retrying after {@code retryDelay}. */
    MqttScooterCommandSender(Clock clock, Publisher publisher, Duration retryDelay) {
        this.connection = null;
        this.clock = clock;
        this.publisher = publisher;
        this.retryDelay = retryDelay;
        this.maxRetryDelay = retryDelay.multipliedBy(8);
    }

    @Override
    public void unlock(String scooterCode, String commandId, Instant sentAt) {
        ScooterCommandMessage command = ScooterCommandMessage.unlock(commandId, sentAt);
        submit(() -> attempt(scooterCode, command, 1), Duration.ZERO);
    }

    private void attempt(String scooterCode, ScooterCommandMessage command, int attempt) {
        try {
            publisher.publish(ScooterCommandMessage.topicOf(scooterCode), command.toJson());
            log.info("Unlock command {} sent to {}", command.commandId(), scooterCode);
        } catch (MqttException | RuntimeException e) {
            if (connection != null) {
                connection.close();
            }
            if (attempt >= MAX_ATTEMPTS) {
                log.error(
                        "Unlock command {} to {} lost after {} attempts: {}",
                        command.commandId(),
                        scooterCode,
                        attempt,
                        e.getMessage());
                return;
            }
            Duration wait = backoff(attempt);
            log.warn(
                    "Unlock command {} to {} not sent ({}), retrying in {}",
                    command.commandId(),
                    scooterCode,
                    e.getMessage(),
                    wait);
            submit(() -> attempt(scooterCode, command, attempt + 1), wait);
        }
    }

    /** retryDelay, then twice as long each time, at most maxRetryDelay. */
    Duration backoff(int attempt) {
        Duration wait = retryDelay.multipliedBy(1L << Math.min(attempt - 1, 20));
        return wait.compareTo(maxRetryDelay) > 0 ? maxRetryDelay : wait;
    }

    private void submit(Runnable task, Duration delay) {
        try {
            worker.schedule(task, delay.toMillis(), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException stopped) {
            log.warn("Shutting down: a scooter command was not sent");
        }
    }

    /** Stops sending and disconnects from the broker. */
    @PreDestroy
    public void close() {
        worker.shutdownNow();
        if (connection != null) {
            connection.close();
        }
    }

    /** The connection to the broker, used only by the worker thread (and {@link #close}). */
    private static final class BrokerConnection {

        private final TelemetryProperties properties;
        private MqttClient client;

        BrokerConnection(TelemetryProperties properties) {
            this.properties = properties;
        }

        synchronized void publish(String topic, byte[] payload) throws MqttException {
            MqttMessage message = new MqttMessage(payload);
            message.setQos(QOS);
            connected().publish(topic, message);
        }

        private MqttClient connected() throws MqttException {
            if (client == null || !client.isConnected()) {
                close();
                MqttClient newClient = new MqttClient(
                        properties.brokerUrl(),
                        properties.clientId() + "-commands-"
                                + UUID.randomUUID().toString().substring(0, 8),
                        new MemoryPersistence());
                MqttConnectOptions options = new MqttConnectOptions();
                options.setCleanSession(true);
                options.setConnectionTimeout(5);
                try {
                    newClient.connect(options);
                } catch (MqttException e) {
                    // The failure to connect is what matters: a failure to close is kept beside it.
                    try {
                        newClient.close();
                    } catch (MqttException closing) {
                        e.addSuppressed(closing);
                    }
                    throw e;
                }
                client = newClient;
            }
            return client;
        }

        synchronized void close() {
            if (client == null) {
                return;
            }
            try {
                if (client.isConnected()) {
                    client.disconnect();
                }
                client.close();
            } catch (MqttException e) {
                log.debug("Error closing the MQTT command client", e);
            }
            client = null;
        }
    }
}
