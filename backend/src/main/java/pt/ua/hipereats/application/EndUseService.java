package pt.ua.hipereats.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.application.port.in.ActiveBookingQuery;
import pt.ua.hipereats.application.port.in.EndUseUseCase;
import pt.ua.hipereats.application.port.in.ReportProblemUseCase;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.PaymentGateway;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.ShiftRepository;
import pt.ua.hipereats.application.port.out.StoreLocation;
import pt.ua.hipereats.application.port.out.StoreLocationRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingRefusedException;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.booking.OvertimeRule;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.PaymentFailedException;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;
import pt.ua.hipereats.domain.fleet.ParkingAreaRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.SlaRule;
import pt.ua.hipereats.domain.shift.Shift;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * A courier ends their use of a scooter at its store (HE-34), and can report a problem with it before
 * (HE-201).
 *
 * <p>The scooter row stays locked while the end is checked and stored. Checked in this order: the use
 * exists and is in progress, it is this courier's, the scooter reports that it is locked (BR12) within
 * the parking area of its own store (BR12), and not at another store (BR6). Then the overtime is
 * charged to the chain (BR7), and the scooter is available again, or in maintenance with an open
 * ticket when the courier reported a problem with it (HE-201), it reported a fault during the use, or
 * its battery is at or below the alert level (BR8); one ticket, for the first of these reasons;
 * the ticket is due by the SLA (BR9). The charge is recorded with the end, and paid through the payment
 * gateway once the end is stored (HE-204): a refused payment leaves the charge FAILED, and the use still ends.
 */
@Service
public class EndUseService implements EndUseUseCase, ActiveBookingQuery, ReportProblemUseCase {

    /** Shifts of the platform last a few hours; the one a use started in began less than a day before. */
    private static final Logger log = LoggerFactory.getLogger(EndUseService.class);

    private static final Duration LONGEST_SHIFT = Duration.ofDays(1);

    private final UserAccountRepository accounts;
    private final BookingRepository bookings;
    private final ScooterRepository scooters;
    private final ShiftRepository shifts;
    private final StoreLocationRepository stores;
    private final TelemetryRepository telemetry;
    private final MaintenanceTicketRepository tickets;
    private final ParkingAreaRule parkingArea;
    private final OvertimeRule overtimeRule;
    private final LowBatteryRule lowBattery;
    private final SlaRule sla;
    private final Clock clock;
    private final TransactionOperations transaction;
    private final ChargeRepository charges;
    private final PaymentGateway payments;

    @SuppressWarnings("java:S107") // one port or rule per dependency
    public EndUseService(
            UserAccountRepository accounts,
            BookingRepository bookings,
            ScooterRepository scooters,
            ShiftRepository shifts,
            StoreLocationRepository stores,
            TelemetryRepository telemetry,
            MaintenanceTicketRepository tickets,
            ParkingAreaRule parkingArea,
            OvertimeRule overtimeRule,
            LowBatteryRule lowBattery,
            SlaRule sla,
            Clock clock,
            TransactionOperations transaction,
            ChargeRepository charges,
            PaymentGateway payments) {
        this.accounts = accounts;
        this.bookings = bookings;
        this.scooters = scooters;
        this.shifts = shifts;
        this.stores = stores;
        this.telemetry = telemetry;
        this.tickets = tickets;
        this.parkingArea = parkingArea;
        this.overtimeRule = overtimeRule;
        this.lowBattery = lowBattery;
        this.sla = sla;
        this.clock = clock;
        this.transaction = transaction;
        this.charges = charges;
        this.payments = payments;
    }

    @Override
    public Booking end(String courierEmail, long bookingId) {
        Ending ending = transaction.execute(status -> endInTransaction(courierEmail, bookingId));
        ending.pendingCharge().ifPresent(this::payOvertime);
        return ending.booking();
    }

    /**
     * The courier reports a problem with the scooter of their use (HE-201, BR8). The scooter row is locked
     * as when the use ends, so that a report and the end of the same use are never stored over each
     * other. Nothing is charged for it (BR11): the ticket opens when the use ends.
     */
    @Override
    public Booking report(String courierEmail, long bookingId, String problem) {
        return transaction.execute(status -> {
            UserAccount courier = accounts.findByEmail(UserAccount.normalizeEmail(courierEmail))
                    .orElseThrow(() -> new NoActiveUseException(bookingId));
            String scooterCode =
                    bookings.findScooterCode(bookingId).orElseThrow(() -> new NoActiveUseException(bookingId));
            scooters.findAndLock(scooterCode)
                    .orElseThrow(() -> new IllegalStateException("Scooter of booking " + bookingId + " not found"));
            Booking booking = bookings.findById(bookingId).orElseThrow(() -> new NoActiveUseException(bookingId));
            if (booking.courierId() != courier.id()) {
                throw new BookingOfAnotherCourierException(bookingId);
            }
            if (booking.status() != BookingStatus.IN_USE) {
                throw new UseNotInProgressException(bookingId);
            }
            return bookings.save(booking.reportProblem(problem));
        });
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Booking> findActive(String courierEmail) {
        return accounts.findByEmail(UserAccount.normalizeEmail(courierEmail))
                .flatMap(courier -> bookings.findActiveByCourier(courier.id()));
    }

    /** The ended use, and its overtime charge still to pay, if the use had overtime after the grace (BR7). */
    private record Ending(Booking booking, Optional<Charge> pendingCharge) {}

    private Ending endInTransaction(String courierEmail, long bookingId) {
        Instant now = clock.instant();
        UserAccount courier = accounts.findByEmail(UserAccount.normalizeEmail(courierEmail))
                .orElseThrow(() -> new NoActiveUseException(bookingId));
        // Only the scooter code before the lock: the booking itself is loaded under the lock, so that
        // of two requests that end the same use at once, the second sees it ended.
        String scooterCode = bookings.findScooterCode(bookingId).orElseThrow(() -> new NoActiveUseException(bookingId));
        Scooter scooter = scooters.findAndLock(scooterCode)
                .orElseThrow(() -> new IllegalStateException("Scooter of use " + bookingId + " not found"));
        Booking booking = bookings.findById(bookingId).orElseThrow(() -> new NoActiveUseException(bookingId));
        if (booking.courierId() != courier.id()) {
            throw new BookingOfAnotherCourierException(bookingId);
        }
        if (booking.status() != BookingStatus.IN_USE) {
            throw new NoActiveUseException(bookingId);
        }
        Booking use = booking;

        // BR12: only a reading taken after the use started tells where the scooter was returned; the
        // last reading before it is the one of the scooter parked before the ride.
        TelemetryReading reading = telemetry
                .findLatest(scooter.code())
                .filter(latest -> latest.timestamp().toInstant().isAfter(use.startedAt()))
                .orElseThrow(() -> new BookingRefusedException(
                        "BR12", "Scooter " + scooter.code() + " has not reported where it is since the use started"));
        if (!reading.locked()) {
            throw new BookingRefusedException(
                    "BR12", "Scooter " + scooter.code() + " is not locked: lock it at the store first");
        }
        checkParkedAtItsStore(scooter, new GeoPosition(reading.latitude(), reading.longitude()));

        BigDecimal overtimeCharge = overtimeRule.charge(overtimeRule.overtime(use.startedAt(), shiftEnd(use), now));
        Booking ended = bookings.save(use.end(now, overtimeCharge));
        // Recorded in the same transaction as the end; paid once the end is stored (see end).
        Optional<Charge> pendingCharge = overtimeCharge.signum() > 0
                ? Optional.of(charges.save(Charge.overtime(bookingId, overtimeCharge, now)))
                : Optional.empty();

        Optional<MaintenanceTicket> ticket = ticketFor(use, reading, scooter.code(), now);
        if (ticket.isPresent()) {
            scooters.update(scooter.endUseInMaintenance(), scooter.state());
            tickets.save(ticket.get());
        } else {
            scooters.update(scooter.endUse(), scooter.state());
        }
        return new Ending(ended, pendingCharge);
    }

    /**
     * BR7: the charge is paid after the end is stored, outside the transaction, so that a slow payment does
     * not hold the scooter. A refusal or no answer leaves the charge FAILED; it is not retried in the MVP.
     */
    private void payOvertime(Charge pending) {
        String reference;
        try {
            reference = payments.charge(pending);
        } catch (PaymentFailedException refusedOrSilent) {
            // The reason has the Stripe error code, never the key; it is what the chain's staff follow up on.
            log.warn(
                    "Charge {} of use {} was not paid: {}",
                    pending.id(),
                    pending.bookingId(),
                    refusedOrSilent.getMessage());
            charges.save(pending.failed());
            return;
        }
        charges.save(pending.paid(reference));
    }

    /** BR12 and BR6: the scooter is locked within the parking area of its own store, not of another. */
    private void checkParkedAtItsStore(Scooter scooter, GeoPosition position) {
        List<StoreLocation> located = stores.findLocated();
        GeoPosition own = located.stream()
                .filter(store -> store.storeId() == scooter.storeId())
                .map(StoreLocation::position)
                .findFirst()
                .orElseThrow(() -> new BookingRefusedException(
                        "BR12", "The store of scooter " + scooter.code() + " has no position on the platform"));
        if (parkingArea.contains(own, position)) {
            return;
        }
        Optional<StoreLocation> other = located.stream()
                .filter(store -> store.storeId() != scooter.storeId())
                .filter(store -> parkingArea.contains(store.position(), position))
                .findFirst();
        if (other.isPresent()) {
            throw new BookingRefusedException(
                    "BR6",
                    "Scooter " + scooter.code() + " is at store " + other.get().name()
                            + ": a use ends only at the scooter's own store");
        }
        throw new BookingRefusedException(
                "BR12",
                "Scooter " + scooter.code() + " is " + parkingArea.metresBetween(own, position)
                        + " m from its store, outside the parking area of " + parkingArea.radiusMeters() + " m");
    }

    /**
     * The end of the shift the use started in (BR7). A use always keeps its shift (HE-32), so a missing
     * shift is a broken invariant.
     */
    private Instant shiftEnd(Booking use) {
        return shifts
                .findStartingBetween(
                        use.courierId(),
                        use.startedAt().minus(LONGEST_SHIFT),
                        use.startedAt().plusSeconds(1))
                .stream()
                .filter(shift -> shift.id() != null && shift.id() == use.shiftId())
                .map(Shift::endsAt)
                .findFirst()
                .orElseThrow(() ->
                        new IllegalStateException("Shift " + use.shiftId() + " of use " + use.id() + " not found"));
    }

    /**
     * The ticket the end of the use opens (BR8), if any; one, for the first reason that holds: the problem
     * the courier reported (HE-201), the fault the scooter reported, or low battery. The courier's report
     * comes first because it says, in their words, what to repair (an assumption of the team). It is due
     * by the SLA (BR9), counted from the end of the use.
     */
    private Optional<MaintenanceTicket> ticketFor(Booking use, TelemetryReading reading, String code, Instant now) {
        Instant dueAt = sla.deadlineFor(now);
        long bookingId = use.id();
        if (use.problem() != null) {
            return Optional.of(MaintenanceTicket.reportedByCourier(code, use.problem(), now, dueAt, bookingId));
        }
        Optional<String> fault = faultDuring(use, reading);
        if (fault.isPresent()) {
            return Optional.of(MaintenanceTicket.fault(code, fault.get(), now, dueAt, bookingId));
        }
        // BR8: the battery is low if it is now, or if the courier was alerted during the use (HE-199).
        if (use.hasLowBatteryAlert() || lowBattery.isLow(reading.batteryPercent())) {
            return Optional.of(MaintenanceTicket.lowBattery(code, now, dueAt, bookingId));
        }
        return Optional.empty();
    }

    /**
     * The fault the scooter reported during the use (BR8), if any: in its latest reading, or the one
     * stored on the use (HE-197), even if later readings report none.
     */
    private Optional<String> faultDuring(Booking use, TelemetryReading latest) {
        if (latest.fault() != null) {
            return Optional.of(latest.fault());
        }
        return Optional.ofNullable(use.faultCode());
    }
}
