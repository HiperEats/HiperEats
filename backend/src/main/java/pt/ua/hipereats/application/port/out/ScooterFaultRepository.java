package pt.ua.hipereats.application.port.out;

import java.util.Optional;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * Outbound port: the latest fault each scooter reported (BR8). A fault reported during a use is handled
 * when the use ends (HE-34), even if later readings report none.
 */
public interface ScooterFaultRepository {

    /** The latest reading of the scooter that reported a fault, if any. */
    Optional<TelemetryReading> findLatestFault(String scooterCode);
}
