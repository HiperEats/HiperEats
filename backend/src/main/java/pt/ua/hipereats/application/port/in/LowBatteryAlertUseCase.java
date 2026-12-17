package pt.ua.hipereats.application.port.in;

import java.time.Instant;

/** Inbound port: the battery a scooter reports in its telemetry, checked against the alert level (HE-199). */
@FunctionalInterface
public interface LowBatteryAlertUseCase {

    /**
     * Alerts the courier of the use in progress when the battery is at or below the alert level (BR8),
     * once per use. A scooter that is not in use, or a battery above the level, changes nothing.
     *
     * @param readAt when the scooter took the reading
     */
    void alert(String scooterCode, int batteryPercent, Instant readAt);
}
