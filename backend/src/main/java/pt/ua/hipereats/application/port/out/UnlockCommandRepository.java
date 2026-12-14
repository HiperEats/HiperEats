package pt.ua.hipereats.application.port.out;

import java.util.List;
import java.util.Optional;
import pt.ua.hipereats.domain.fleet.UnlockCommand;

/** Outbound port: the unlock commands sent to the scooters and their acknowledgement (BR12, HE-196). */
public interface UnlockCommandRepository {

    /** Stores the command, new or changed. */
    void save(UnlockCommand command);

    /**
     * Stores a resend or a give-up, only while the command is still pending.
     *
     * @return false when the acknowledgement was stored first, and nothing was changed
     */
    boolean saveIfPending(UnlockCommand command);

    /**
     * Marks the command as acknowledged, changing only its status: a resend stored meanwhile keeps its
     * attempts and the time of its last attempt.
     *
     * @return false when there is no such command or it was already acknowledged
     */
    boolean markAcknowledged(String scooterCode, String commandId);

    /** The command with this id sent to this scooter. */
    Optional<UnlockCommand> find(String scooterCode, String commandId);

    /** The commands still waiting for their acknowledgement. */
    List<UnlockCommand> findPending();
}
