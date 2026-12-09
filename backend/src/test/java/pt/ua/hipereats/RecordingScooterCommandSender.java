package pt.ua.hipereats;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import pt.ua.hipereats.application.port.out.ScooterCommandSender;

/**
 * The commands the platform sends to the scooters (BR12), recorded instead of published on MQTT: the
 * application context of the integration tests has no broker. {@code MqttScooterCommandSenderIT}
 * covers the MQTT adapter itself.
 */
public class RecordingScooterCommandSender implements ScooterCommandSender {

    private final List<String> unlocked = new CopyOnWriteArrayList<>();

    @Override
    public void unlock(String scooterCode) {
        unlocked.add(scooterCode);
    }

    /** The codes of the scooters sent an unlock command, oldest first. */
    public List<String> unlocked() {
        return List.copyOf(unlocked);
    }
}
