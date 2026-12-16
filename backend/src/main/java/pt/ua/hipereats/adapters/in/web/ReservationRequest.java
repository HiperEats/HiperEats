package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import pt.ua.hipereats.application.port.in.ReserveScooterCommand;

/**
 * Body of {@code POST /api/v1/bookings/reservations}: a courier reserves a scooter for a delivery order
 * (HE-33, HE-215). The reservation keeps the order's address and distance. An invalid body is refused
 * with {@code 400 Bad Request}.
 */
public record ReservationRequest(
        @Schema(description = "The code of the scooter to reserve", requiredMode = Schema.RequiredMode.REQUIRED)
        String scooterCode,

        @Schema(
                description = "The id of the delivery order, from GET /api/v1/orders?open=true",
                requiredMode = Schema.RequiredMode.REQUIRED)
        Long orderId) {

    public ReservationRequest {
        if (scooterCode == null || scooterCode.isBlank()) {
            throw new IllegalArgumentException("scooterCode is required");
        }
        if (orderId == null || orderId <= 0) {
            throw new IllegalArgumentException("orderId is required and positive");
        }
    }

    ReserveScooterCommand toCommand() {
        return new ReserveScooterCommand(scooterCode, orderId);
    }
}
