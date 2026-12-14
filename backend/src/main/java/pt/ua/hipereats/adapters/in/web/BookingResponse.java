package pt.ua.hipereats.adapters.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;

/**
 * A booking as the API shows it (HE-32).
 *
 * @param problem the problem the courier reported during the use (HE-201); left out when there is none
 */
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
                description = "HE-201: the problem the courier reported with the scooter during the use, as"
                        + " they wrote it; left out when there is none",
                example = "The brakes are loose")
        @JsonInclude(JsonInclude.Include.NON_NULL)
        String problem) {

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
                booking.problem());
    }
}
