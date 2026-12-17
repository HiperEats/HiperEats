package pt.ua.hipereats.application;

import java.time.Instant;
import pt.ua.hipereats.application.port.out.DeliveryOrderRepository;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/**
 * The delivery order a courier books a scooter for (HE-215): it must exist (404), be for the courier's
 * own store (422) and, to be taken, still be open (409) and not be held by another booking (409). Shared by the reservation, the
 * start of a use and the scooter listing.
 */
final class BookingOrders {

    private final DeliveryOrderRepository orders;

    BookingOrders(DeliveryOrderRepository orders) {
        this.orders = orders;
    }

    /** The order, to read its distance; not locked, so it works in a read-only transaction. */
    DeliveryOrder readFor(UserAccount courier, long orderId) {
        return ofCourierStore(courier, orders.findById(orderId).orElseThrow(() -> new OrderNotFoundException(orderId)));
    }

    /**
     * The order, locked until the booking is stored, so that of two couriers who take it at once the
     * second sees it taken. An order created before {@code openSince} is no longer listed to the couriers
     * ({@code hipereats.orders.open-for}), so it cannot be booked either.
     */
    DeliveryOrder lockFor(UserAccount courier, long orderId, Instant openSince) {
        DeliveryOrder order = ofCourierStore(
                courier, orders.findAndLock(orderId).orElseThrow(() -> new OrderNotFoundException(orderId)));
        if (order.createdAt().isBefore(openSince)) {
            throw new OrderClosedException(orderId);
        }
        if (orders.isTaken(orderId)) {
            throw new OrderAlreadyTakenException(orderId);
        }
        return order;
    }

    void assign(DeliveryOrder order, long bookingId) {
        orders.assign(order.id(), bookingId);
    }

    private static DeliveryOrder ofCourierStore(UserAccount courier, DeliveryOrder order) {
        if (courier.storeId() == null || order.storeId() != courier.storeId()) {
            throw new OrderOfAnotherStoreException(order.id());
        }
        return order;
    }
}
