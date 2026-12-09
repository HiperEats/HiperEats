package pt.ua.hipereats.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.in.ReserveScooterCommand;
import pt.ua.hipereats.application.port.in.ReserveScooterUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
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
 * A courier reserves a scooter for a delivery (HE-33). The scooter row is locked while the reservation
 * is checked and stored, so of two couriers who reserve the same scooter at once the second gets a
 * conflict.
 *
 * <p>Checked in this order: the scooter exists, it belongs to the courier's store (BR6), the courier is
 * on shift (BR3), has no other active booking (BR4), the scooter is available, the delivery is inside
 * the radius (BR2), the scooter type serves it (BR14) and the battery covers it (BR1).
 */
@Service
public class ReserveScooterService implements ReserveScooterUseCase {

    /** Shifts of the platform last a few hours; one that covers now started less than a day ago. */
    private static final Duration LONGEST_SHIFT = Duration.ofDays(1);

    private final UserAccountRepository accounts;
    private final ScooterRepository scooters;
    private final ShiftRepository shifts;
    private final BookingRepository bookings;
    private final TelemetryRepository telemetry;
    private final RangeRule rangeRule;
    private final ScooterTypeRule typeRule;
    private final DeliveryRadiusRule radiusRule;
    private final ReservationRule reservationRule;
    private final Clock clock;
    private final TransactionOperations transaction;

    @SuppressWarnings("java:S107") // one port or rule per dependency
    public ReserveScooterService(
            UserAccountRepository accounts,
            ScooterRepository scooters,
            ShiftRepository shifts,
            BookingRepository bookings,
            TelemetryRepository telemetry,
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
        this.rangeRule = rangeRule;
        this.typeRule = typeRule;
        this.radiusRule = radiusRule;
        this.reservationRule = reservationRule;
        this.clock = clock;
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
        Scooter scooter = scooters.findAndLock(command.scooterCode())
                .orElseThrow(() -> new ScooterNotFoundException(command.scooterCode()));
        if (courier.storeId() == null || scooter.storeId() != courier.storeId()) {
            throw new BookingRefusedException("BR6", "Scooter " + scooter.code() + " belongs to another store");
        }
        long shiftId = currentShift(courier.id(), now)
                .orElseThrow(() -> new BookingRefusedException("BR3", "The courier is not on shift"));
        if (bookings.findActiveByCourier(courier.id()).isPresent()) {
            throw new BookingRefusedException("BR4", "The courier already has an active booking");
        }
        Scooter reserved = scooter.reserve();
        checkDelivery(scooter, command);

        Booking reservation = Booking.reservation(
                courier.id(),
                scooter.code(),
                command.deliveryAddress().strip(),
                command.deliveryDistanceKm(),
                shiftId,
                now);
        scooters.update(reserved, scooter.state());
        return bookings.save(reservation);
    }

    /** The id of the courier's shift that covers this moment (BR3), if any; as in StartUseService. */
    private Optional<Long> currentShift(long courierId, Instant now) {
        return shifts.findStartingBetween(courierId, now.minus(LONGEST_SHIFT), now.plusSeconds(1)).stream()
                .filter(shift -> shift.covers(now))
                .map(Shift::id)
                .findFirst();
    }

    private void checkDelivery(Scooter scooter, ReserveScooterCommand command) {
        BigDecimal distance = command.deliveryDistanceKm();
        if (distance == null
                || command.deliveryAddress() == null
                || command.deliveryAddress().isBlank()) {
            throw new BookingRefusedException("BR2", "A reservation needs the delivery address and its distance");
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
