package pt.ua.hipereats.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.in.CourierBookingQuery;
import pt.ua.hipereats.application.port.in.StartUseCommand;
import pt.ua.hipereats.application.port.in.StartUseUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ScooterCommandSender;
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

/**
 * A courier starts a use of a scooter (HE-32): right away, or of the scooter they reserved (BR5).
 *
 * <p>The scooter row stays locked while the use is checked and stored, so of two couriers who start
 * a use of the same scooter at once the second sees it in use and gets a conflict. The unlock command
 * (BR12) is sent only after the use is committed, so a use that fails to be stored never unlocks a
 * scooter.
 *
 * <p>A reservation of another scooter that is past its validity is expired first (BR5), so it no longer
 * counts for BR4.
 *
 * <p>Checked in this order: the scooter exists, it belongs to the courier's store (BR6), it is
 * available or reserved by this courier with a valid reservation (BR5), the courier is on shift (BR3),
 * has no other active booking (BR4); then, for a use without a reservation, the delivery radius (BR2),
 * the scooter type (BR14) and the range (BR1). A reservation keeps the delivery it was checked for
 * when it was made (HE-33).
 */
@Service
public class StartUseService implements StartUseUseCase, CourierBookingQuery {

    private static final Logger log = LoggerFactory.getLogger(StartUseService.class);

    private final UserAccountRepository accounts;
    private final ScooterRepository scooters;
    private final BookingRepository bookings;
    private final ScooterCommandSender commands;
    private final BookingEligibility eligibility;
    private final ReservationRule reservationRule;
    private final ReservationExpiry expiry;
    private final Clock clock;
    private final TransactionOperations transaction;

    @SuppressWarnings("java:S107") // one port or rule per dependency
    public StartUseService(
            UserAccountRepository accounts,
            ScooterRepository scooters,
            ShiftRepository shifts,
            BookingRepository bookings,
            TelemetryRepository telemetry,
            ScooterCommandSender commands,
            RangeRule rangeRule,
            ScooterTypeRule typeRule,
            DeliveryRadiusRule radiusRule,
            ReservationRule reservationRule,
            Clock clock,
            TransactionOperations transaction) {
        this.accounts = accounts;
        this.scooters = scooters;
        this.bookings = bookings;
        this.commands = commands;
        this.eligibility = new BookingEligibility(shifts, telemetry, radiusRule, typeRule, rangeRule);
        this.reservationRule = reservationRule;
        this.expiry = new ReservationExpiry(scooters, bookings, reservationRule);
        this.clock = clock;
        this.transaction = transaction;
    }

    @Override
    public Booking start(String courierEmail, StartUseCommand command) {
        Booking use = transaction.execute(status -> startInTransaction(courierEmail, command));
        try {
            commands.unlock(use.scooterCode());
        } catch (RuntimeException e) {
            // The use is stored: a failure to send the command must not turn it into an error.
            log.error("Unlock command to {} not sent", use.scooterCode(), e);
        }
        return use;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Booking> findForCourier(String courierEmail, long bookingId) {
        return accounts.findByEmail(UserAccount.normalizeEmail(courierEmail))
                .flatMap(
                        courier -> bookings.findById(bookingId).filter(booking -> booking.courierId() == courier.id()));
    }

    private Booking startInTransaction(String courierEmail, StartUseCommand command) {
        Instant now = clock.instant();
        UserAccount courier = accounts.findByEmail(UserAccount.normalizeEmail(courierEmail))
                .orElseThrow(() -> new BookingRefusedException("BR6", "The courier works at no store"));
        expireOwnStaleReservationOfAnotherScooter(courier.id(), command.scooterCode(), now);
        Scooter scooter = scooters.findAndLock(command.scooterCode())
                .orElseThrow(() -> new ScooterNotFoundException(command.scooterCode()));
        eligibility.checkStore(courier, scooter);
        Optional<Booking> active = bookings.findActiveByCourier(courier.id());
        Optional<Booking> ownReservation = active.filter(booking -> booking.isReservationOf(scooter.code()));
        Optional<Booking> reservation =
                ownReservation.filter(booking -> reservationRule.isValidAt(booking.reservedAt(), now));
        if (ownReservation.isPresent() && reservation.isEmpty()) {
            // The scooter is released by the expiry job (HE-33, BR5); here the expired reservation only cannot be used.
            throw new ReservationExpiredException(scooter.code());
        }
        if (reservation.isPresent() && (command.deliveryAddress() != null || command.deliveryDistanceKm() != null)) {
            throw new DeliveryNotAllowedException();
        }
        Scooter inUse = reservation.isPresent() ? scooter.startReservedUse() : scooter.startUse();
        long shiftId = eligibility
                .currentShift(courier.id(), now)
                .orElseThrow(() -> new BookingRefusedException("BR3", "The courier is not on shift"));

        Booking use;
        if (reservation.isPresent()) {
            use = reservation.get().startUse(shiftId, now);
        } else {
            if (active.isPresent()) {
                throw new BookingRefusedException("BR4", "The courier already has an active booking");
            }
            checkDelivery(scooter, command);
            use = Booking.startUse(
                    courier.id(),
                    scooter.code(),
                    command.deliveryAddress().strip(),
                    command.deliveryDistanceKm(),
                    shiftId,
                    now);
        }
        scooters.update(inUse, scooter.state());
        return bookings.save(use);
    }

    /**
     * The courier's reservation of another scooter that is past its validity is expired before the checks,
     * so that it does not block this use for BR4 until the expiry job runs (BR5). A reservation of the
     * scooter asked for is left alone: the check below says it has expired.
     */
    private void expireOwnStaleReservationOfAnotherScooter(long courierId, String scooterCode, Instant now) {
        bookings.findActiveByCourier(courierId)
                .filter(booking -> booking.status() == BookingStatus.RESERVED)
                .filter(booking -> !booking.isReservationOf(scooterCode))
                .filter(booking -> !reservationRule.isValidAt(booking.reservedAt(), now))
                .ifPresent(booking -> expiry.expireIfInvalid(booking, now));
    }

    private void checkDelivery(Scooter scooter, StartUseCommand command) {
        BigDecimal distance = command.deliveryDistanceKm();
        if (distance == null
                || command.deliveryAddress() == null
                || command.deliveryAddress().isBlank()) {
            throw new DeliveryRequiredException();
        }
        eligibility.checkDelivery(scooter, distance);
    }
}
