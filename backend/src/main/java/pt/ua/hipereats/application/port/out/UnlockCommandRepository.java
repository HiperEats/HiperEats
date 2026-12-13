package pt.ua.hipereats.application.port.out;

import java.util.List;
import java.util.Optional;
import pt.ua.hipereats.domain.fleet.UnlockCommand;

/** Outbound port: the unlock commands sent to the scooters and their acknowledgement (BR12, HE-196). */
public interface UnlockCommandRepository {

    /** Stores the command, new or changed. */
    void save(UnlockCommand command);

    /** The command with this id sent to this scooter. */
    Optional<UnlockCommand> find(String scooterCode, String commandId);

    /** The commands still waiting for their acknowledgement. */
    List<UnlockCommand> findPending();
}
