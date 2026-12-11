package pt.ua.hipereats.adapters.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.ChargeStatus;
import pt.ua.hipereats.domain.charge.ChargeType;

/**
 * A charge to the hypermarket chain (HE-204, BR7; HE-203, BR11). {@code chargedTo} is always {@code CHAIN}:
 * nothing is ever charged to a courier. An overtime charge names its use, a damage charge its ticket; the other
 * one is null.
 */
public record ChargeResponse(
        long id,
        Long bookingId,
        Long maintenanceTicketId,
        ChargeType type,
        BigDecimal amount,
        String currency,
        ChargeStatus status,
        String chargedTo,
        Instant createdAt) {

    static ChargeResponse from(Charge charge) {
        return new ChargeResponse(
                charge.id(),
                charge.bookingId(),
                charge.maintenanceTicketId(),
                charge.type(),
                charge.amount(),
                "EUR",
                charge.status(),
                "CHAIN",
                charge.createdAt());
    }
}
