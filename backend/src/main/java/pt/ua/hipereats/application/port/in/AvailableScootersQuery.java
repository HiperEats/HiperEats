package pt.ua.hipereats.application.port.in;

import java.math.BigDecimal;
import java.util.List;

/** Inbound port: the scooters of the courier's own store that the courier can take for a delivery (HE-31). */
public interface AvailableScootersQuery {

    /**
     * The available scooters of the courier's own store (the store on the courier's account, HE-35)
     * whose battery covers a delivery at this distance (BR1) and whose type serves it (BR14), ordered
     * by code. A scooter that has not reported its battery yet is not listed; a courier without a
     * store sees none.
     *
     * @param courierEmail the email of the courier's account
     */
    List<AvailableScooter> availableFor(String courierEmail, BigDecimal deliveryDistanceKm);

    /**
     * As {@link #availableFor}, for the distance of a delivery order of the courier's store (HE-215).
     *
     * @throws pt.ua.hipereats.application.OrderNotFoundException if there is no such order
     * @throws pt.ua.hipereats.application.OrderOfAnotherStoreException if it is for another store
     */
    List<AvailableScooter> availableForOrder(String courierEmail, long orderId);
}
