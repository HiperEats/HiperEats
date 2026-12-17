package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.charge.Charge;

/**
 * A charge to the chain on the list of the chain manager and the admin (HE-206).
 *
 * @param charge      the charge to the chain
 * @param scooterCode the scooter of the use the charge is for
 * @param storeName   the store the scooter belongs to
 */
public record ChargeListing(Charge charge, String scooterCode, String storeName) {}
