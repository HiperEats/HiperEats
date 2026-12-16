package pt.ua.hipereats.application.port.in;

/**
 * What a courier sends to reserve a scooter (HE-33): the scooter and the delivery order it is for
 * (HE-215), whose distance the platform knows.
 */
public record ReserveScooterCommand(String scooterCode, long orderId) {}
