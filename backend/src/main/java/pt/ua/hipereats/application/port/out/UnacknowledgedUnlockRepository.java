package pt.ua.hipereats.application.port.out;

import java.util.List;
import pt.ua.hipereats.application.port.in.UnacknowledgedUnlock;

/** Outbound port: the unlock commands left unacknowledged, with the store of their scooter (HE-63). */
public interface UnacknowledgedUnlockRepository {

    /** The scooters whose latest unlock command is unacknowledged, the oldest command first. */
    List<UnacknowledgedUnlock> findUnacknowledged();
}
