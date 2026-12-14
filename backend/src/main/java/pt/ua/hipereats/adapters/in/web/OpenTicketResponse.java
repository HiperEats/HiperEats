package pt.ua.hipereats.adapters.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.application.port.in.OpenTicket;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.SlaStatus;
import pt.ua.hipereats.domain.maintenance.TicketReason;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/**
 * A ticket on the list of open tickets (HE-62): the fields of {@link MaintenanceTicketResponse}, and
 * what the technician needs to choose the next one.
 *
 * @param faultCode      the fault the scooter reported; null unless the reason is {@link TicketReason#FAULT}
 * @param description    what the operator wrote; null unless the reason is {@link TicketReason#OPERATOR_REPORT}
 * @param dueAt          the SLA deadline (BR9)
 * @param slaStatus      whether the ticket is at risk or breached (BR16)
 * @param technicianName who the ticket is assigned to; null while nobody is
 * @param closable       whether the caller can close it now (HE-203)
 * @param chargeIfDamaged what closing it with a damage would charge the chain (BR11)
 */
public record OpenTicketResponse(
        long id,
        String scooterCode,
        String storeName,
        TicketReason reason,
        String faultCode,
        String description,
        TicketStatus status,
        Instant openedAt,
        Instant dueAt,
        SlaStatus slaStatus,
        Long technicianId,
        String technicianName,
        boolean closable,
        BigDecimal chargeIfDamaged) {

    static OpenTicketResponse from(OpenTicket open) {
        MaintenanceTicket ticket = open.ticket();
        return new OpenTicketResponse(
                ticket.id(),
                ticket.scooterCode(),
                open.storeName(),
                ticket.reason(),
                ticket.faultCode(),
                ticket.description(),
                ticket.status(),
                ticket.openedAt(),
                ticket.dueAt(),
                open.slaStatus(),
                ticket.technicianId(),
                open.technicianName(),
                open.closable(),
                open.chargeIfDamaged());
    }
}
