package pt.ua.hipereats.application.port.in;

import java.math.BigDecimal;

/**
 * What a courier sends to reserve a scooter (HE-33).
 *
 * @param deliveryAddress    the address as text, as the courier gives it
 * @param deliveryDistanceKm distance from the store to the address; sent by the client until HE-215
 */
public record ReserveScooterCommand(String scooterCode, String deliveryAddress, BigDecimal deliveryDistanceKm) {}
