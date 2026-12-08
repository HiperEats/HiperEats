package pt.ua.hipereats.adapters.in.web;

import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;

/** A booking as the API shows it (HE-32). */
public record BookingResponse(
        long id,
        String scooterCode,
        BookingStatus status,
        String deliveryAddress,
        BigDecimal deliveryDistanceKm,
        long shiftId,
        Instant reservedAt,
        Instant startedAt) {

    static BookingResponse from(Booking booking) {
        return new BookingResponse(
                booking.id(),
                booking.scooterCode(),
                booking.status(),
                booking.deliveryAddress(),
                booking.deliveryDistanceKm(),
                booking.shiftId(),
                booking.reservedAt(),
                booking.startedAt());
    }
}
