package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import pt.ua.hipereats.application.port.in.CourierUse;

/** A use of the logged-in courier as the dashboard shows it (HE-39): duration, distance (BR10) and overtime (BR7). */
public record CourierUseResponse(
        @Schema(description = "The booking of the use; the id of GET /api/v1/bookings/{id} and of the end of the use")
        long id,

        @Schema(description = "The scooter the courier used")
        String scooterCode,

        @Schema(description = "The store of the scooter, where the use starts and ends (BR6)")
        String storeName,

        @Schema(description = "When the use started") Instant startedAt,

        @Schema(description = "When the use ended; null while the courier is still using the scooter")
        Instant endedAt,

        @Schema(description = "IN_PROGRESS while the courier uses the scooter, ENDED once the use is ended")
        CourierUse.State state,

        @Schema(description = "The whole minutes the use has lasted; counted up to now while it is in progress")
        long durationMinutes,

        @Schema(
                description =
                        "The kilometres the use covered, to one decimal (BR10, HE-198); null while it is in progress")
        BigDecimal distanceKm,

        @Schema(
                description =
                        "The euros of overtime charged to the chain for this use (BR7), 0 when there is none; null while it is in progress")
        BigDecimal overtimeCharge) {

    static CourierUseResponse from(CourierUse use) {
        return new CourierUseResponse(
                use.id(),
                use.scooterCode(),
                use.storeName(),
                use.startedAt(),
                use.endedAt(),
                use.state(),
                use.durationMinutes(),
                use.distanceKm(),
                use.overtimeCharge());
    }
}
