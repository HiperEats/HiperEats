package pt.ua.hipereats.application.port.in;

import java.math.BigDecimal;

/**
 * What a courier sends to start a use (HE-32).
 *
 * @param deliveryAddress    required unless the courier holds the scooter's reservation, which keeps its own
 * @param deliveryDistanceKm as above; sent by the client until HE-215 (team decision of 1 Dec)
 */
public record StartUseCommand(String scooterCode, String deliveryAddress, BigDecimal deliveryDistanceKm) {
}
