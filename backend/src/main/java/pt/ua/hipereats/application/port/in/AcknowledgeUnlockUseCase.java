package pt.ua.hipereats.application.port.in;

/** Inbound port: a scooter acknowledges an unlock command (BR12, HE-196). */
public interface AcknowledgeUnlockUseCase {

    /** Marks the command as acknowledged; an unknown command is ignored. */
    void acknowledge(String scooterCode, String commandId);
}
