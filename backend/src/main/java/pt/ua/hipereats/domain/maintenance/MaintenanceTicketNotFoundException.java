package pt.ua.hipereats.domain.maintenance;

/** There is no maintenance ticket with this id (HE-202). */
public class MaintenanceTicketNotFoundException extends RuntimeException {

    public MaintenanceTicketNotFoundException(long ticketId) {
        super("No maintenance ticket with id " + ticketId);
    }
}
