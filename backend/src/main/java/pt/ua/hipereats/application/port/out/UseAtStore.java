package pt.ua.hipereats.application.port.out;

import java.math.BigDecimal;
import pt.ua.hipereats.domain.booking.Booking;

/**
 * A use with the store of its scooter and the kilometres it covered (HE-39, BR10).
 *
 * @param use        the booking of the use, in progress or ended
 * @param storeName  the store of the scooter
 * @param distanceKm the kilometres the use covered so far; zero while no distance is recorded (HE-198)
 */
public record UseAtStore(Booking use, String storeName, BigDecimal distanceKm) {}
