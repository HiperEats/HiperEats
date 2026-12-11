package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import pt.ua.hipereats.application.port.in.StartUseCommand;

/**
 * Body of {@code POST /api/v1/bookings}: a courier starts a use (HE-32). An invalid body is refused
 * while it is read, with {@code 400 Bad Request}.
 *
 * <p>The delivery (address and distance) is given together, or left out entirely to start the use
 * of the scooter the courier reserved, which keeps the delivery it was reserved for. Until HE-215 the
 * client sends the distance (team decision of 1 Dec, an MVP limitation).
 *
 * <p>Starting the use of a reserved scooter with a delivery is refused (400): the use keeps the
 * reservation's.
 *
 * @param deliveryDistanceKm km from the store to the address, positive, at most 2 decimal places
 */
public record StartUseRequest(
        @Schema(description = "The code of the scooter", requiredMode = Schema.RequiredMode.REQUIRED)
        String scooterCode,

        @Schema(
                description = "The address of the delivery; with deliveryDistanceKm, or both left out to start"
                        + " the use of the scooter the courier reserved")
        String deliveryAddress,

        @Schema(
                description = "Km from the store to the address, greater than 0, at most 9999.99 and 2"
                        + " decimal places; sent by the client until HE-215")
        BigDecimal deliveryDistanceKm) {

    /** The column is NUMERIC(6, 2): kilometres to the hundredth (10 m). */
    private static final int MAX_DECIMALS = 2;

    private static final BigDecimal MAX_DISTANCE_KM = new BigDecimal("9999.99");

    public StartUseRequest {
        if (scooterCode == null || scooterCode.isBlank()) {
            throw new IllegalArgumentException("scooterCode is required");
        }
        if ((deliveryAddress == null) != (deliveryDistanceKm == null)) {
            throw new IllegalArgumentException("deliveryAddress and deliveryDistanceKm go together");
        }
        if (deliveryAddress != null && deliveryAddress.isBlank()) {
            throw new IllegalArgumentException("deliveryAddress must not be blank");
        }
        if (deliveryDistanceKm != null && deliveryDistanceKm.signum() <= 0) {
            throw new IllegalArgumentException("deliveryDistanceKm must be positive");
        }
        if (deliveryDistanceKm != null
                && deliveryDistanceKm.stripTrailingZeros().scale() > MAX_DECIMALS) {
            throw new IllegalArgumentException("deliveryDistanceKm has at most 2 decimal places");
        }
        if (deliveryDistanceKm != null && deliveryDistanceKm.compareTo(MAX_DISTANCE_KM) > 0) {
            throw new IllegalArgumentException("deliveryDistanceKm must be at most " + MAX_DISTANCE_KM);
        }
    }

    StartUseCommand toCommand() {
        return new StartUseCommand(scooterCode, deliveryAddress, deliveryDistanceKm);
    }
}
