package pt.ua.hipereats.domain.maintenance;

/** Only an operator, or the technician the ticket is assigned to, closes it (HE-203): otherwise forbidden. */
public class TicketClosingForbiddenException extends RuntimeException {

    public TicketClosingForbiddenException(Long ticketId) {
        super("The account cannot close maintenance ticket " + ticketId);
    }
}
