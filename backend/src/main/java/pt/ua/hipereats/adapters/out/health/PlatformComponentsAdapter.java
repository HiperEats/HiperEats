package pt.ua.hipereats.adapters.out.health;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.adapters.out.telemetry.MqttTelemetrySubscriber;
import pt.ua.hipereats.application.port.out.PlatformComponents;

/**
 * The checks of the platform health page (HE-486): the database answers a connection check, the
 * telemetry subscriber is subscribed to the broker, and the telemetry of the simulator has a last
 * arrival. The subscriber is missing when telemetry is disabled, and then the broker and the
 * simulator are reported as not up.
 */
@Component
public class PlatformComponentsAdapter implements PlatformComponents {

    /** How long the database check waits for an answer, in seconds. */
    private static final int DATABASE_TIMEOUT_SECONDS = 2;

    private final DataSource dataSource;
    private final ObjectProvider<MqttTelemetrySubscriber> telemetry;

    public PlatformComponentsAdapter(DataSource dataSource, ObjectProvider<MqttTelemetrySubscriber> telemetry) {
        this.dataSource = dataSource;
        this.telemetry = telemetry;
    }

    /**
     * Answers within {@link #DATABASE_TIMEOUT_SECONDS}: when the database does not answer in time, the
     * check is down, and the page is not held by the pool's own wait (HE-486).
     */
    @Override
    public boolean databaseUp() {
        CompletableFuture<Boolean> answer = new CompletableFuture<>();
        Thread.ofVirtual().start(() -> answer.complete(databaseAnswers()));
        try {
            return answer.get(DATABASE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (TimeoutException | ExecutionException e) {
            return false;
        }
    }

    /** Runs on its own thread; any failure, even an unexpected one, is a database that is down. */
    private boolean databaseAnswers() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.isValid(DATABASE_TIMEOUT_SECONDS);
        } catch (SQLException | RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean brokerSubscribed() {
        MqttTelemetrySubscriber subscriber = telemetry.getIfAvailable();
        return subscriber != null && subscriber.isSubscribed();
    }

    @Override
    public Optional<Instant> lastTelemetryAt() {
        MqttTelemetrySubscriber subscriber = telemetry.getIfAvailable();
        return subscriber == null ? Optional.empty() : subscriber.lastMessageAt();
    }
}
