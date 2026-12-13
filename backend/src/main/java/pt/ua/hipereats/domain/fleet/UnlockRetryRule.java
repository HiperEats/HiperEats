package pt.ua.hipereats.domain.fleet;

import java.time.Duration;
import java.time.Instant;

/**
 * BR12: an unlock command is sent again, with the same id, when the scooter has not acknowledged it
 * in time, up to a number of attempts; then it stays unacknowledged (HE-196, team decision of 30 Nov:
 * 10 s and 3 attempts, from configuration).
 *
 * @param ackTimeout  how long to wait for the acknowledgement of each attempt
 * @param maxAttempts how many times a command is sent at most
 */
public record UnlockRetryRule(Duration ackTimeout, int maxAttempts) {

    /** What to do with a command at a moment. */
    public enum Next {
        /** Nothing yet: acknowledged, given up, or still within the wait. */
        WAIT,
        /** Send it again, with the same id. */
        RESEND,
        /** Its last attempt got no acknowledgement: it stays unacknowledged. */
        GIVE_UP
    }

    /** What to do with {@code command} at {@code now}. */
    public Next next(UnlockCommand command, Instant now) {
        return Next.WAIT;
    }
}
