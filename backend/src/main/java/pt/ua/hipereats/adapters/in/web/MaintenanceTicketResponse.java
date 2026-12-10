package pt.ua.hipereats.adapters.in.web;

import java.time.Instant;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/**
 * A maintenance ticket as the API shows it (HE-200).
 *
 * @param reason the problem, as the operator wrote it
 * @param dueAt  the SLA deadline (BR9)
 */
public record MaintenanceTicketResponse(
        long id, String scooterCode, String reason, TicketStatus status, Instant openedAt, Instant dueAt) {

    static MaintenanceTicketResponse from(MaintenanceTicket ticket) {
        return new MaintenanceTicketResponse(
                ticket.id(),
                ticket.scooterCode(),
                ticket.description(),
                ticket.status(),
                ticket.openedAt(),
                ticket.dueAt());
    }
}
