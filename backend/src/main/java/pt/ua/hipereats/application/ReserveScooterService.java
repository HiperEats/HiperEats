package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.in.ReserveScooterCommand;
import pt.ua.hipereats.application.port.in.ReserveScooterUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.DeliveryOrderRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.ShiftRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingRefusedException;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.DeliveryRadiusRule;
import pt.ua.hipereats.domain.fleet.RangeRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.fleet.ScooterTypeRule;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/**
 * A courier reserves a scooter for a delivery (HE-33). The scooter row is locked while the reservation
 * is checked and stored, so of two couriers who reserve the same scooter at once the second gets a
 * conflict.
 *
 * <p>Checked in this order: the scooter exists, it belongs to the courier's store (BR6), the courier is
 * on shift (BR3), has no other active booking (BR4), the scooter is available, the delivery is inside
 * the radius (BR2), the scooter type serves it (BR14) and the battery covers it (BR1). The delivery is
 * the order's (HE-215): it must exist (404), be for the courier's store (422) and not be held by another
 * booking (409); its row is locked, so two couriers cannot take it at once.
 *
 * <p>A reservation of the courier that is past its validity is expired before these checks (BR5), so it
 * no longer counts for BR4.
 */
@Service
public class ReserveScooterService implements ReserveScooterUseCase {

    private final UserAccountRepository accounts;
    private final ScooterRepository scooters;
    private final BookingRepository bookings;
    private final BookingEligibility eligibility;
    private final BookingOrders orders;
    private final ReservationExpiry expiry;
    private final ReservationRule reservationRule;
    private final Clock clock;
    private final Duration openFor;
    private final TransactionOperations transaction;

    @SuppressWarnings("java:S107") // one port or rule per dependency
    public ReserveScooterService(
            UserAccountRepository accounts,
            ScooterRepository scooters,
            ShiftRepository shifts,
            BookingRepository bookings,
            DeliveryOrderRepository orders,
            TelemetryRepository telemetry,
            RangeRule rangeRule,
            ScooterTypeRule typeRule,
            DeliveryRadiusRule radiusRule,
            ReservationRule reservationRule,
            Clock clock,
            TransactionOperations transaction,
            @Value("${hipereats.orders.open-for}") Duration openFor) {
        this.accounts = accounts;
        this.scooters = scooters;
        this.bookings = bookings;
        this.eligibility = new BookingEligibility(shifts, telemetry, radiusRule, typeRule, rangeRule);
        this.orders = new BookingOrders(orders);
        this.expiry = new ReservationExpiry(scooters, bookings, reservationRule);
        this.reservationRule = reservationRule;
        this.clock = clock;
        this.openFor = openFor;
        this.transaction = transaction;
    }

    @Override
    public Booking reserve(String courierEmail, ReserveScooterCommand command) {
        return transaction.execute(status -> reserveInTransaction(courierEmail, command));
    }

    private Booking reserveInTransaction(String courierEmail, ReserveScooterCommand command) {
        Instant now = clock.instant();
        UserAccount courier = accounts.findByEmail(UserAccount.normalizeEmail(courierEmail))
                .orElseThrow(() -> new BookingRefusedException("BR6", "The courier works at no store"));
        expireOwnStaleReservation(courier.id(), now);
        Scooter scooter = scooters.findAndLock(command.scooterCode())
                .orElseThrow(() -> new ScooterNotFoundException(command.scooterCode()));
        eligibility.checkStore(courier, scooter);
        long shiftId = eligibility
                .currentShift(courier.id(), now)
                .orElseThrow(() -> new BookingRefusedException("BR3", "The courier is not on shift"));
        if (bookings.findActiveByCourier(courier.id()).isPresent()) {
            throw new BookingRefusedException("BR4", "The courier already has an active booking");
        }
        Scooter reserved = scooter.reserve();
        DeliveryOrder order = orders.lockFor(courier, command.orderId(), now.minus(openFor));
        eligibility.checkDelivery(scooter, order.distanceKm());

        Booking reservation = Booking.reservation(
                courier.id(),
                scooter.code(),
                order.deliveryAddress(),
                order.distanceKm(),
                shiftId,
                now,
                reservationRule.validUntil(now));
        scooters.update(reserved, scooter.state());
        Booking saved = bookings.save(reservation);
        orders.assign(order, saved.id());
        return saved;
    }

    /**
     * The courier's reservation that is past its validity is expired before the scooter is locked: if it
     * holds the scooter asked for, that scooter is then read as available. A valid reservation is left as
     * it is, and it still counts for BR4.
     */
    private void expireOwnStaleReservation(long courierId, Instant now) {
        bookings.findActiveByCourier(courierId)
                .filter(booking -> booking.status() == BookingStatus.RESERVED)
                .filter(booking -> !reservationRule.isValidAt(booking, now))
                .ifPresent(booking -> expiry.expireIfInvalid(booking, now));
    }
}
