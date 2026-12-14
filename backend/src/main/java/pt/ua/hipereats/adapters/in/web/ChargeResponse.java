package pt.ua.hipereats.adapters.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.application.port.in.ChargeListing;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.ChargeStatus;
import pt.ua.hipereats.domain.charge.ChargeType;

/**
 * A charge to the hypermarket chain (HE-204, BR7). {@code chargedTo} is always {@code CHAIN}: nothing is
 * ever charged to a courier. {@code scooterCode} and {@code storeName} are the scooter and the store of the
 * use the charge is for (HE-206).
 */
public record ChargeResponse(
        long id,
        long bookingId,
        ChargeType type,
        BigDecimal amount,
        String currency,
        ChargeStatus status,
        String chargedTo,
        String scooterCode,
        String storeName,
        Instant createdAt) {

    static ChargeResponse from(ChargeListing listing) {
        Charge charge = listing.charge();
        return new ChargeResponse(
                charge.id(),
                charge.bookingId(),
                charge.type(),
                charge.amount(),
                "EUR",
                charge.status(),
                "CHAIN",
                listing.scooterCode(),
                listing.storeName(),
                charge.createdAt());
    }
}
