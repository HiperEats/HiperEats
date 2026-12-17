package pt.ua.hipereats.application.port.in;

import java.util.List;

/** Inbound port: the courier dashboard, the uses of the logged-in courier (HE-39). */
public interface CourierUsesQuery {

    /**
     * The courier's own uses: the one in progress first, then the ended ones, the most recent first.
     * A reservation, or a booking cancelled or expired before it became a use, is not a use.
     *
     * @param courierEmail the email of the courier's account
     */
    List<CourierUse> usesOf(String courierEmail);
}
