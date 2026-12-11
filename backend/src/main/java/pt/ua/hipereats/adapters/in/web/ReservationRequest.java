package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import pt.ua.hipereats.application.port.in.ReserveScooterCommand;

/**
 * Body of {@code POST /api/v1/bookings/reservations}: a courier reserves a scooter for a delivery
 * (HE-33). Both the address and the distance are required: a reservation keeps the delivery it was
 * checked for. An invalid body is refused with {@code 400 Bad Request}.
 *
 * @param deliveryDistanceKm km from the store to the address, positive, at most 2 decimal places
 */
public record ReservationRequest(
        @Schema(description = "The code of the scooter to reserve", requiredMode = Schema.RequiredMode.REQUIRED)
        String scooterCode,

        @Schema(description = "The address of the delivery", requiredMode = Schema.RequiredMode.REQUIRED)
        String deliveryAddress,

        @Schema(
                description = "Km from the store to the address, greater than 0 and with at most 2 decimal"
                        + " places; sent by the client until HE-215",
                requiredMode = Schema.RequiredMode.REQUIRED)
        BigDecimal deliveryDistanceKm) {

    private static final int MAX_DECIMALS = 2;

    public ReservationRequest {
        if (scooterCode == null || scooterCode.isBlank()) {
            throw new IllegalArgumentException("scooterCode is required");
        }
        if (deliveryAddress == null || deliveryAddress.isBlank()) {
            throw new IllegalArgumentException("deliveryAddress is required");
        }
        if (deliveryDistanceKm == null || deliveryDistanceKm.signum() <= 0) {
            throw new IllegalArgumentException("deliveryDistanceKm must be positive");
        }
        if (deliveryDistanceKm.stripTrailingZeros().scale() > MAX_DECIMALS) {
            throw new IllegalArgumentException("deliveryDistanceKm has at most 2 decimal places");
        }
    }

    ReserveScooterCommand toCommand() {
        return new ReserveScooterCommand(scooterCode, deliveryAddress, deliveryDistanceKm);
    }
}
