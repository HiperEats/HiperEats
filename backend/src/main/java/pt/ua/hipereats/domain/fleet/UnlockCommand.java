package pt.ua.hipereats.domain.fleet;

import java.time.Instant;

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

    /** A command just sent for the first time. */
    public static UnlockCommand sent(String commandId, String scooterCode, Instant sentAt) {
        throw new UnsupportedOperationException("HE-196: not implemented yet");
    }

    /** The same command sent once more at {@code sentAt}. */
    public UnlockCommand resentAt(Instant sentAt) {
        throw new UnsupportedOperationException("HE-196: not implemented yet");
    }

    /** The command, acknowledged by the scooter. */
    public UnlockCommand acknowledged() {
        throw new UnsupportedOperationException("HE-196: not implemented yet");
    }

    /** The command, given up after its last attempt. */
    public UnlockCommand unacknowledged() {
        throw new UnsupportedOperationException("HE-196: not implemented yet");
    }
}
