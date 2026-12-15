package pt.ua.hipereats.application.port.out;

import java.time.Instant;
import java.util.Optional;

/** Outbound port: the checks of the components of the platform, for the health page (HE-486). */
public interface PlatformComponents {

    /** Whether the database answers. */
    boolean databaseUp();

    /** Whether the telemetry subscriber is connected to the MQTT broker and subscribed to the telemetry. */
    boolean brokerSubscribed();

    /** When the last telemetry message arrived from the simulator, if one has arrived since the start. */
    Optional<Instant> lastTelemetryAt();
}
