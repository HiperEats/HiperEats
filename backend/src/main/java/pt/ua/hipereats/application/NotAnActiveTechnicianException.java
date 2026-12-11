package pt.ua.hipereats.application;

/** The account a ticket is assigned to is not an active technician (HE-202). */
public class NotAnActiveTechnicianException extends RuntimeException {

    public NotAnActiveTechnicianException(long accountId) {
        super("Account " + accountId + " is not an active technician");
    }
}
