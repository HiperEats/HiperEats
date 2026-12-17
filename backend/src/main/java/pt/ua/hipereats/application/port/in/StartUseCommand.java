package pt.ua.hipereats.application.port.in;

/**
 * What a courier sends to start a use (HE-32).
 *
 * @param orderId the delivery order the use is for (HE-215); null to start the use of the scooter the
 *                courier reserved, which keeps the order of its reservation
 */
public record StartUseCommand(String scooterCode, Long orderId) {}
