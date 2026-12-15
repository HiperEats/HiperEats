package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.application.port.in.ChargeListing;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.ChargeStatus;
import pt.ua.hipereats.domain.charge.ChargeType;

/**
 * A charge to the hypermarket chain (HE-204, BR7; HE-205, BR11). {@code chargedTo} is always {@code CHAIN}:
 * nothing is ever charged to a courier. An overtime charge names its use, a damage charge its ticket; the other
 * one is null. {@code scooterCode} and {@code storeName} are the scooter and the store the charge is for
 * (HE-206).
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

        @Schema(description = "The code of the scooter of the use the charge is for (HE-206).")
        String scooterCode,

        @Schema(description = "The name of the store the scooter of that use belongs to (HE-206).")
        String storeName,

        Instant createdAt) {

    static ChargeResponse from(ChargeListing listing) {
        return from(listing.charge(), listing.scooterCode(), listing.storeName());
    }

    /**
     * A charge on its own, as the closing of a ticket returns it (HE-203, BR11): that answer already names the
     * scooter in the ticket, so the scooter and the store are left null.
     */
    static ChargeResponse from(Charge charge) {
        return from(charge, null, null);
    }

    private static ChargeResponse from(Charge charge, String scooterCode, String storeName) {
        return new ChargeResponse(
                charge.id(),
                charge.bookingId(),
                charge.maintenanceTicketId(),
                charge.type(),
                charge.amount(),
                "EUR",
                charge.status(),
                "CHAIN",
                scooterCode,
                storeName,
                charge.createdAt());
    }
}
