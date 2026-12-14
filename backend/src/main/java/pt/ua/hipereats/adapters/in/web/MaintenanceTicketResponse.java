package pt.ua.hipereats.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import pt.ua.hipereats.application.port.in.ClosedTicket;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.TicketReason;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/**
 * A maintenance ticket as the API shows it (HE-200), in the same format for every ticket, also those
 * opened at the end of a use (HE-34).
 *
 * @param reason       why the ticket was opened
 * @param description  what the operator wrote; null unless the reason is {@link TicketReason#OPERATOR_REPORT}
 * @param dueAt        the SLA deadline (BR9)
 * @param technicianId the account of the technician it is assigned to (HE-202); null while it is open
 * @param damageCharge the damage charge that closing the ticket created, PAID or FAILED (BR11); left out of the JSON
 *                     unless the ticket was closed with a damage, so that the other tickets keep their format
 */
public record MaintenanceTicketResponse(
        long id,
        String scooterCode,
        TicketReason reason,
        String description,
        TicketStatus status,
        Instant openedAt,
        Instant dueAt,
        Long technicianId,
        @JsonInclude(JsonInclude.Include.NON_NULL) ChargeResponse damageCharge) {

    static MaintenanceTicketResponse from(MaintenanceTicket ticket) {
        return from(ticket, null);
    }

    /** The ticket as the closing left it, with the damage charge the closing created, if any (HE-203, BR11). */
    static MaintenanceTicketResponse closed(ClosedTicket closed) {
        return from(
                closed.ticket(), closed.damageCharge().map(ChargeResponse::from).orElse(null));
    }

    private static MaintenanceTicketResponse from(MaintenanceTicket ticket, ChargeResponse damageCharge) {
        return new MaintenanceTicketResponse(
                ticket.id(),
                ticket.scooterCode(),
                ticket.reason(),
                ticket.description(),
                ticket.status(),
                ticket.openedAt(),
                ticket.dueAt(),
                ticket.technicianId(),
                damageCharge);
    }
}
