package pt.ua.hipereats.adapters.out.persistence;

import java.math.BigDecimal;

/**
 * A use with the name of the store of its scooter and the kilometres it covered, as the query of the
 * courier's uses reads them (HE-39). The distance is null while no distance is recorded (HE-198).
 */
record UseRow(BookingEntity use, String storeName, BigDecimal distanceKm) {}
