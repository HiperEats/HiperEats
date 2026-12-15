package pt.ua.hipereats.application.port.out;

import java.util.List;

/** Outbound port: the uses of a courier, with the store of their scooter and the distance each covered (HE-39). */
public interface CourierUseRepository {

    /**
     * The uses of the courier, in progress or ended, in no particular order. Reservations and bookings
     * cancelled or expired are not uses.
     */
    List<UseAtStore> findUsesOf(long courierId);
}
