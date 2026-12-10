package pt.ua.hipereats.application;

/** The courier has no use in progress with this id (HE-34). */
public class NoActiveUseException extends RuntimeException {

    public NoActiveUseException(long bookingId) {
        super("No use " + bookingId + " in progress");
    }
}
