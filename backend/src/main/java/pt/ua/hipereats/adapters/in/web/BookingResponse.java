package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;

/** A booking as the API shows it (HE-32); with the low-battery alert of a use (HE-199). */
public record BookingResponse(
        long id,
        String scooterCode,
        BookingStatus status,
        String deliveryAddress,
        BigDecimal deliveryDistanceKm,
        long shiftId,
        Instant reservedAt,
        Instant startedAt,

        @Schema(
                description =
                        "True once the battery of the use has reached the low-battery alert level (BR8, HE-199): the courier should return the scooter. Raised once per use; false for a reservation.")
        boolean lowBattery) {

    static BookingResponse from(Booking booking) {
        return new BookingResponse(
                booking.id(),
                booking.scooterCode(),
                booking.status(),
                booking.deliveryAddress(),
                booking.deliveryDistanceKm(),
                booking.shiftId(),
                booking.reservedAt(),
                booking.startedAt(),
                booking.hasLowBatteryAlert());
    }
}
