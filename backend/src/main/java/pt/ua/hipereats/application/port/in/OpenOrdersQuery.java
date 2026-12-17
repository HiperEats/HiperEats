package pt.ua.hipereats.application.port.in;

import java.util.List;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/** Inbound port: the delivery orders a courier can take (HE-215). */
public interface OpenOrdersQuery {

    /**
     * The orders of the courier's own store (from the account) that no booking holds, created in the
     * last open window ({@code hipereats.orders.open-for}), the newest first. A courier without a store
     * sees none.
     */
    List<DeliveryOrder> openOrdersFor(String courierEmail);
}
