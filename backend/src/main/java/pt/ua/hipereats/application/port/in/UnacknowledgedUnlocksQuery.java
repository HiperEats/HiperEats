package pt.ua.hipereats.application.port.in;

import java.util.List;
import pt.ua.hipereats.application.port.out.UnacknowledgedUnlock;

/** Inbound port: the scooters with an unacknowledged unlock command, for the operator dashboard (HE-63). */
public interface UnacknowledgedUnlocksQuery {

    /** Every scooter whose latest unlock command stayed unacknowledged (BR12), the longest waiting first. */
    List<UnacknowledgedUnlock> unacknowledgedUnlocks();
}
