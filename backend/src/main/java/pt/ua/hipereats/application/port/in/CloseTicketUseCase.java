package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.TicketDamage;

/** Inbound port: an operator, or a technician who may close the ticket, closes a maintenance ticket (HE-203). */
public interface CloseTicketUseCase {

    /**
     * @param actorEmail the email of the logged-in account
     * @param damage     what the technician recorded about the scooter; a damage is charged to the chain (BR11)
     * @return the ticket, resolved; its scooter is available again (BR11)
     * @throws pt.ua.hipereats.domain.maintenance.MaintenanceTicketNotFoundException if there is no such ticket
     * @throws pt.ua.hipereats.domain.maintenance.TicketClosingForbiddenException if the account is neither an
     *         operator, nor a technician while the ticket has no technician, nor the technician it is assigned to
     * @throws pt.ua.hipereats.domain.maintenance.TicketAlreadyResolvedException if the ticket is resolved
     */
    MaintenanceTicket close(long ticketId, String actorEmail, TicketDamage damage);
}
