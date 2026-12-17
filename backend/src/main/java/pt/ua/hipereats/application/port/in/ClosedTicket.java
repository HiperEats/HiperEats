package pt.ua.hipereats.application.port.in;

import java.util.Optional;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/**
 * A ticket closed by {@link CloseTicketUseCase}: the ticket, resolved, and the damage charge the closing created,
 * with the status the payment left it in (BR11).
 *
 * @param ticket       the ticket, resolved; its scooter is available again, or inactive when it is missing
 * @param damageCharge the charge to the chain for the damage, PAID or FAILED; empty when nothing was damaged
 */
public record ClosedTicket(MaintenanceTicket ticket, Optional<Charge> damageCharge) {}
