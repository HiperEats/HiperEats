package pt.ua.hipereats.adapters.in.web;

import java.time.Instant;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.TicketReason;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/**
 * A maintenance ticket as the API shows it (HE-200), in the same format for every ticket, also those
 * opened at the end of a use (HE-34).
 *
 * @param reason       why the ticket was opened
 * @param description what the operator wrote; null unless the reason is {@link TicketReason#OPERATOR_REPORT}
 * @param dueAt       the SLA deadline (BR9)
 * @param technicianId the account of the technician the ticket is assigned to (HE-202); null while it is open
 */
public record MaintenanceTicketResponse(
        long id,
        String scooterCode,
        TicketReason reason,
        String description,
        TicketStatus status,
        Instant openedAt,
        Instant dueAt,
        Long technicianId) {

    static MaintenanceTicketResponse from(MaintenanceTicket ticket) {
        return new MaintenanceTicketResponse(
                ticket.id(),
                ticket.scooterCode(),
                ticket.reason(),
                ticket.description(),
                ticket.status(),
                ticket.openedAt(),
                ticket.dueAt(),
                ticket.technicianId());
    }
}
