package pt.ua.hipereats.domain.fleet;

import java.time.Instant;
import java.util.Objects;

/**
 * An unlock command sent to a scooter (BR12, HE-196). A resend keeps the same {@code commandId}, so
 * that the scooter acknowledges it again without starting a second trip.
 *
 * @param commandId   identifies the command per scooter
 * @param firstSentAt when the first attempt was sent (shown to the operator, HE-63)
 * @param lastSentAt  when the latest attempt was sent; the wait for the acknowledgement starts here
 * @param attempts    how many times it was sent, 1 for the first
 */
public record UnlockCommand(
        String commandId,
        String scooterCode,
        Instant firstSentAt,
        Instant lastSentAt,
        int attempts,
        UnlockCommandStatus status) {

    public UnlockCommand {
        Objects.requireNonNull(commandId, "commandId");
        Objects.requireNonNull(scooterCode, "scooterCode");
        Objects.requireNonNull(firstSentAt, "firstSentAt");
        Objects.requireNonNull(lastSentAt, "lastSentAt");
        Objects.requireNonNull(status, "status");
        if (attempts < 1) {
            throw new IllegalArgumentException("a command is sent at least once");
        }
    }

    /** A command just sent for the first time. */
    public static UnlockCommand sent(String commandId, String scooterCode, Instant sentAt) {
        return new UnlockCommand(commandId, scooterCode, sentAt, sentAt, 1, UnlockCommandStatus.PENDING);
    }

    /** The same command sent once more at {@code sentAt}. */
    public UnlockCommand resentAt(Instant sentAt) {
        return new UnlockCommand(commandId, scooterCode, firstSentAt, sentAt, attempts + 1, status);
    }

    /** The command, acknowledged by the scooter. */
    public UnlockCommand acknowledged() {
        return withStatus(UnlockCommandStatus.ACKNOWLEDGED);
    }

    /** The command, given up after its last attempt. */
    public UnlockCommand unacknowledged() {
        return withStatus(UnlockCommandStatus.UNACKNOWLEDGED);
    }

    private UnlockCommand withStatus(UnlockCommandStatus newStatus) {
        return new UnlockCommand(commandId, scooterCode, firstSentAt, lastSentAt, attempts, newStatus);
    }
}
