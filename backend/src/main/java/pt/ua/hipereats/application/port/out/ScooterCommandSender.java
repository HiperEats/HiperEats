package pt.ua.hipereats.application.port.out;

/** Outbound port: commands from the platform to a scooter (telemetry contract, AGENTS.md section 6). */
public interface ScooterCommandSender {

    /** Sends the scooter the command to unlock (BR12). */
    void unlock(String scooterCode);
}
