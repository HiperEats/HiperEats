package pt.ua.hipereats.application.port.out;

import java.time.Instant;

/** Outbound port: commands from the platform to a scooter (telemetry contract, AGENTS.md section 6). */
public interface ScooterCommandSender {

    /** Sends the scooter the command to unlock (BR12). */
    void unlock(String scooterCode);

    /**
     * Sends the scooter the unlock command {@code commandId}; a resend passes the same id (BR12, HE-196).
     */
    default void unlock(String scooterCode, String commandId, Instant sentAt) {
        throw new UnsupportedOperationException("HE-196: not implemented yet");
    }
}
