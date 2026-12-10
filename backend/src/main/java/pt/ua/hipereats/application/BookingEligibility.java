package pt.ua.hipereats.application;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import pt.ua.hipereats.application.port.out.ShiftRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.booking.BookingRefusedException;
import pt.ua.hipereats.domain.fleet.DeliveryRadiusRule;
import pt.ua.hipereats.domain.fleet.RangeRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterTypeRule;
import pt.ua.hipereats.domain.shift.Shift;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/**
 * The business rules a booking of a scooter must meet, shared by starting a use (HE-32) and reserving
 * one (HE-33): the store (BR6), the shift (BR3), the delivery radius (BR2), the scooter type (BR14) and
 * the range (BR1). The rules are checked in the services, which hold the scooter lock.
 */
final class BookingEligibility {

    /** Shifts of the platform last a few hours; one that covers now started less than a day ago. */
    private static final Duration LONGEST_SHIFT = Duration.ofDays(1);

    private final ShiftRepository shifts;
    private final TelemetryRepository telemetry;
    private final DeliveryRadiusRule radiusRule;
    private final ScooterTypeRule typeRule;
    private final RangeRule rangeRule;

    BookingEligibility(
            ShiftRepository shifts,
            TelemetryRepository telemetry,
            DeliveryRadiusRule radiusRule,
            ScooterTypeRule typeRule,
            RangeRule rangeRule) {
        this.shifts = shifts;
        this.telemetry = telemetry;
        this.radiusRule = radiusRule;
        this.typeRule = typeRule;
        this.rangeRule = rangeRule;
    }

    /** BR6: the scooter belongs to the courier's store. */
    void checkStore(UserAccount courier, Scooter scooter) {
        if (courier.storeId() == null || scooter.storeId() != courier.storeId()) {
            throw new BookingRefusedException("BR6", "Scooter " + scooter.code() + " belongs to another store");
        }
    }

    /**
     * The id of the courier's shift that covers this moment (BR3), if any. The query ends a second after
     * now, so that a shift starting exactly now is found whatever the precision of the database
     * (PostgreSQL keeps microseconds); {@link Shift#covers} then applies the bounds of BR3.
     */
    Optional<Long> currentShift(long courierId, Instant now) {
        return shifts.findStartingBetween(courierId, now.minus(LONGEST_SHIFT), now.plusSeconds(1)).stream()
                .filter(shift -> shift.covers(now))
                .map(Shift::id)
                .findFirst();
    }

    /** BR2, BR14 and BR1 for a delivery at this distance from the store, with the latest battery. */
    void checkDelivery(Scooter scooter, BigDecimal distance) {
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
