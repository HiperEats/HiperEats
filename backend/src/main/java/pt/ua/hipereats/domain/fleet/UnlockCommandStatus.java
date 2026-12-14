package pt.ua.hipereats.domain.fleet;

/** Where an unlock command stands (BR12, HE-196). */
public enum UnlockCommandStatus {
    /** Sent, and waiting for the scooter's acknowledgement. */
    PENDING,
    /** The scooter acknowledged it. */
    ACKNOWLEDGED,
    /** No acknowledgement after the last attempt: the operator sees it (HE-63). */
    UNACKNOWLEDGED
}
