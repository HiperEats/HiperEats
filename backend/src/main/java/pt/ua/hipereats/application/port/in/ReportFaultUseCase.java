package pt.ua.hipereats.application.port.in;

import java.time.Instant;

/** Inbound port: a scooter reports a fault in its telemetry (HE-197). */
@FunctionalInterface
public interface ReportFaultUseCase {

    /**
     * Handles the fault by the state of the scooter (BR8). The scooter repeats its fault in every
     * reading, so this is called again for a fault already handled, and then changes nothing.
     *
     * @param reportedAt when the scooter took the reading with the fault
     */
    void report(String scooterCode, String faultCode, Instant reportedAt);
}
