package pt.ua.hipereats.adapters.out.health;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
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

    @Override
    public boolean databaseUp() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.isValid(DATABASE_TIMEOUT_SECONDS);
        } catch (SQLException e) {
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
