package pt.ua.hipereats.adapters.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;

/** A use the courier ended (HE-34), with what its overtime costs the chain (BR7). */
public record EndedUseResponse(
        long id, String scooterCode, BookingStatus status, Instant startedAt, Instant endedAt, Charge overtimeCharge) {

    /**
     * An amount charged to the hypermarket chain, never to the courier (BR7).
     *
     * @param chargedTo always {@code CHAIN}
     */
    public record Charge(BigDecimal amount, String currency, String chargedTo) {}

    static EndedUseResponse from(Booking use) {
        return new EndedUseResponse(
                use.id(),
                use.scooterCode(),
                use.status(),
                use.startedAt(),
                use.endedAt(),
                new Charge(use.overtimeCharge(), "EUR", "CHAIN"));
    }
}
