package pt.ua.hipereats.application.port.in;

/** Inbound port: the platform unlocks a scooter when a use starts (BR12, HE-32, HE-196). */
public interface UnlockScooterUseCase {

    /** Sends the scooter a new unlock command and waits for its acknowledgement. */
    void unlock(String scooterCode);
}
