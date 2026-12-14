package pt.ua.hipereats;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import pt.ua.hipereats.application.port.out.ScooterCommandSender;

/**
 * The commands the platform sends to the scooters (BR12), recorded instead of published on MQTT: the
 * application context of the integration tests has no broker. {@code MqttScooterCommandSenderIT}
 * covers the MQTT adapter itself.
 */
public class RecordingScooterCommandSender implements ScooterCommandSender {

    /** One unlock command as the scooter would receive it (HE-196). */
    public record Unlock(String scooterCode, String commandId, Instant sentAt) {}

    private final List<Unlock> sent = new CopyOnWriteArrayList<>();

    @Override
    public void unlock(String scooterCode, String commandId, Instant sentAt) {
        sent.add(new Unlock(scooterCode, commandId, sentAt));
    }

    /** The codes of the scooters sent an unlock command, oldest first; a resend counts again. */
    public List<String> unlocked() {
        return sent.stream().map(Unlock::scooterCode).toList();
    }

    /** The unlock commands sent to this scooter, oldest first, resends included (HE-196). */
    public List<Unlock> unlockCommandsTo(String scooterCode) {
        return sent.stream()
                .filter(command -> command.scooterCode().equals(scooterCode))
                .toList();
    }
}
