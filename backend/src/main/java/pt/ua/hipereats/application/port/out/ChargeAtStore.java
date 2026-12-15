package pt.ua.hipereats.application.port.out;

import pt.ua.hipereats.domain.charge.Charge;

/**
 * A stored charge with the names of the use it belongs to (HE-206).
 *
 * @param charge      the charge to the chain
 * @param scooterCode the scooter of the use the charge is for
 * @param storeName   the store the scooter belongs to
 */
public record ChargeAtStore(Charge charge, String scooterCode, String storeName) {}
