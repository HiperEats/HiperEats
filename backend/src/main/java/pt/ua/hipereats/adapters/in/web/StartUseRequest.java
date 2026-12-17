package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import pt.ua.hipereats.application.port.in.StartUseCommand;

/**
 * Body of {@code POST /api/v1/bookings}: a courier starts a use (HE-32). An invalid body is refused
 * while it is read, with {@code 400 Bad Request}.
 *
 * <p>The use is for a delivery order (HE-215), whose distance the platform knows; the order is left out to
 * start the use of the scooter the courier reserved, which keeps the order it was reserved for. Starting
 * the use of a reserved scooter with an order is refused (400).
 */
public record StartUseRequest(
        @Schema(description = "The code of the scooter", requiredMode = Schema.RequiredMode.REQUIRED)
        String scooterCode,

        @Schema(
                description = "The id of the delivery order, from GET /api/v1/orders?open=true; left out to start"
                        + " the use of the scooter the courier reserved")
        Long orderId) {

    public StartUseRequest {
        if (scooterCode == null || scooterCode.isBlank()) {
            throw new IllegalArgumentException("scooterCode is required");
        }
        if (orderId != null && orderId <= 0) {
            throw new IllegalArgumentException("orderId must be positive");
        }
    }

    StartUseCommand toCommand() {
        return new StartUseCommand(scooterCode, orderId);
    }
}
