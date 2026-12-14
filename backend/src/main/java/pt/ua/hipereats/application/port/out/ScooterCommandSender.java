package pt.ua.hipereats.application.port.out;

import java.time.Instant;

/** Outbound port: commands from the platform to a scooter (telemetry contract, AGENTS.md section 6). */
public interface ScooterCommandSender {

    /**
     * Sends the scooter the unlock command {@code commandId} (BR12). A resend passes the same id, so the
     * scooter acknowledges it again without starting a second trip (HE-196).
     */
    void unlock(String scooterCode, String commandId, Instant sentAt);
}
