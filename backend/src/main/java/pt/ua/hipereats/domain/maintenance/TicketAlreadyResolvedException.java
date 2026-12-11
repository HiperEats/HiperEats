package pt.ua.hipereats.domain.maintenance;

/** A resolved ticket cannot be assigned again (HE-202): a state conflict. */
public class TicketAlreadyResolvedException extends RuntimeException {

    public TicketAlreadyResolvedException(Long ticketId) {
        super("Maintenance ticket " + ticketId + " is already resolved");
    }
}
