package pt.ua.hipereats.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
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
import pt.ua.hipereats.domain.booking.ReservationRule;
import pt.ua.hipereats.domain.fleet.DeliveryRadiusRule;
import pt.ua.hipereats.domain.fleet.RangeRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.fleet.ScooterTypeRule;
import pt.ua.hipereats.domain.shift.Shift;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * A courier starts a use of a scooter (HE-32): right away, or of the scooter they reserved (BR5).
 *
 * <p>The scooter row stays locked while the use is checked and stored, so of two couriers who start
 * a use of the same scooter at once the second sees it in use and gets a conflict. The unlock command
 * (BR12) is sent only after the use is committed, so a use that fails to be stored never unlocks a
 * scooter.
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

    /** Shifts of the platform last a few hours; one that covers now started less than a day ago. */
    private static final Duration LONGEST_SHIFT = Duration.ofDays(1);

    private final UserAccountRepository accounts;
    private final ScooterRepository scooters;
    private final ShiftRepository shifts;
    private final BookingRepository bookings;
    private final TelemetryRepository telemetry;
    private final ScooterCommandSender commands;
    private final RangeRule rangeRule;
    private final ScooterTypeRule typeRule;
    private final DeliveryRadiusRule radiusRule;
    private final ReservationRule reservationRule;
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
        this.shifts = shifts;
        this.bookings = bookings;
        this.telemetry = telemetry;
        this.commands = commands;
        this.rangeRule = rangeRule;
        this.typeRule = typeRule;
        this.radiusRule = radiusRule;
        this.reservationRule = reservationRule;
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
        Scooter scooter = scooters.findAndLock(command.scooterCode())
                .orElseThrow(() -> new ScooterNotFoundException(command.scooterCode()));
        if (courier.storeId() == null || scooter.storeId() != courier.storeId()) {
            throw new BookingRefusedException("BR6", "Scooter " + scooter.code() + " belongs to another store");
        }
        Optional<Booking> active = bookings.findActiveByCourier(courier.id());
        Optional<Booking> ownReservation = active.filter(booking -> booking.isReservationOf(scooter.code()));
        Optional<Booking> reservation =
                ownReservation.filter(booking -> reservationRule.isValidAt(booking.reservedAt(), now));
        if (ownReservation.isPresent() && reservation.isEmpty()) {
            // Expiring the reservation (scooter available again) is HE-33's; here it only cannot be used.
            throw new ReservationExpiredException(scooter.code());
        }
        if (reservation.isPresent() && (command.deliveryAddress() != null || command.deliveryDistanceKm() != null)) {
            throw new DeliveryNotAllowedException();
        }
        Scooter inUse = reservation.isPresent() ? scooter.startReservedUse() : scooter.startUse();
        long shiftId = currentShift(courier.id(), now)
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
     * The id of the courier's shift that covers this moment (BR3), if any. The query ends a second
     * after now, so that a shift starting exactly now is found whatever the precision of the database
     * (PostgreSQL keeps microseconds); {@link Shift#covers} then applies the bounds of BR3.
     */
    private Optional<Long> currentShift(long courierId, Instant now) {
        return shifts.findStartingBetween(courierId, now.minus(LONGEST_SHIFT), now.plusSeconds(1)).stream()
                .filter(shift -> shift.covers(now))
                .map(Shift::id)
                .findFirst();
    }

    private void checkDelivery(Scooter scooter, StartUseCommand command) {
        BigDecimal distance = command.deliveryDistanceKm();
        if (distance == null
                || command.deliveryAddress() == null
                || command.deliveryAddress().isBlank()) {
            throw new DeliveryRequiredException();
        }
        if (!radiusRule.covers(distance)) {
            throw new BookingRefusedException(
                    "BR2",
                    "The delivery address is " + distance + " km from the store, beyond the delivery radius of "
                            + radiusRule.radiusKm() + " km");
        }
        if (!typeRule.serves(scooter.type(), distance)) {
            throw new BookingRefusedException("BR14", "A delivery " + distance + " km away needs a long-range scooter");
        }
        int battery = telemetry
                .findLatest(scooter.code())
                .map(TelemetryReading::batteryPercent)
                .orElseThrow(() -> new BookingRefusedException(
                        "BR1", "Scooter " + scooter.code() + " has not reported its battery yet"));
        if (!rangeRule.covers(scooter.type(), battery, distance)) {
            throw new BookingRefusedException(
                    "BR1",
                    "The battery (" + battery + " %) does not cover " + rangeRule.requiredRangeKm(distance)
                            + " km, the round trip with its margin");
        }
    }
}
