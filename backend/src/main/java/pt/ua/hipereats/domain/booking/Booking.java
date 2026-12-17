package pt.ua.hipereats.domain.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * A courier's booking of a scooter: a reservation (HE-33) or a use (HE-32), for one delivery.
 *
 * @param id                 null until the booking is stored
 * @param deliveryAddress    the address of the delivery order it serves (HE-215)
 * @param deliveryDistanceKm distance from the store to the address, computed by the platform for the order
 * @param shiftId            the shift the booking was made in, then the one its use started in (BR3)
 * @param reservedAt         when the scooter was reserved; null for a use started right away
 * @param startedAt          when the use started; null while it is a reservation
 * @param endedAt            when the use ended (HE-34); null until then
 * @param overtimeCharge     what the chain is charged for the overtime of the ended use, in euros (BR7);
 *                           null until the use ends
 * @param faultCode          the latest fault the scooter reported during the use (HE-197), handled when
 *                           the use ends (BR8); null when it reported none
 * @param problem            the latest problem the courier reported with the scooter during the use
 *                           (HE-201), handled when the use ends (BR8); null when they reported none
 * @param lowBatteryAt       when the battery of the use first reached the low-battery alert level
 *                           (HE-199, BR8); null while it has not
 * @param reservedUntil       when the reservation stops holding the scooter, fixed when it is made with the
 *                           validity then in effect (HE-483, BR5); null for a use started right away, and for
 *                           a reservation made before it was kept
 */
public record Booking(
        Long id,
        long courierId,
        String scooterCode,
        BookingStatus status,
        String deliveryAddress,
        BigDecimal deliveryDistanceKm,
        long shiftId,
        Instant reservedAt,
        Instant startedAt,
        Instant endedAt,
        BigDecimal overtimeCharge,
        String faultCode,
        String problem,
        Instant lowBatteryAt,
        Instant reservedUntil) {

    /** The longest problem a courier can report, in characters (as long as a ticket's description). */
    public static final int MAX_PROBLEM_LENGTH = 500;

    /** A booking without an end of reservation kept. */
    public Booking(
            Long id,
            long courierId,
            String scooterCode,
            BookingStatus status,
            String deliveryAddress,
            BigDecimal deliveryDistanceKm,
            long shiftId,
            Instant reservedAt,
            Instant startedAt,
            Instant endedAt,
            BigDecimal overtimeCharge,
            String faultCode,
            String problem,
            Instant lowBatteryAt) {
        this(
                id,
                courierId,
                scooterCode,
                status,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                endedAt,
                overtimeCharge,
                faultCode,
                problem,
                lowBatteryAt,
                null);
    }

    /** A booking whose courier reported no problem and whose battery was never low during the use. */
    public Booking(
            Long id,
            long courierId,
            String scooterCode,
            BookingStatus status,
            String deliveryAddress,
            BigDecimal deliveryDistanceKm,
            long shiftId,
            Instant reservedAt,
            Instant startedAt,
            Instant endedAt,
            BigDecimal overtimeCharge,
            String faultCode) {
        this(
                id,
                courierId,
                scooterCode,
                status,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                endedAt,
                overtimeCharge,
                faultCode,
                null,
                null);
    }

    /** A booking whose scooter reported no fault during the use. */
    public Booking(
            Long id,
            long courierId,
            String scooterCode,
            BookingStatus status,
            String deliveryAddress,
            BigDecimal deliveryDistanceKm,
            long shiftId,
            Instant reservedAt,
            Instant startedAt,
            Instant endedAt,
            BigDecimal overtimeCharge) {
        this(
                id,
                courierId,
                scooterCode,
                status,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                endedAt,
                overtimeCharge,
                null);
    }

    /** A booking whose use has not ended. */
    public Booking(
            Long id,
            long courierId,
            String scooterCode,
            BookingStatus status,
            String deliveryAddress,
            BigDecimal deliveryDistanceKm,
            long shiftId,
            Instant reservedAt,
            Instant startedAt) {
        this(
                id,
                courierId,
                scooterCode,
                status,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                null,
                null);
    }

    public Booking {
        Objects.requireNonNull(scooterCode, "scooterCode");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(deliveryAddress, "deliveryAddress");
        Objects.requireNonNull(deliveryDistanceKm, "deliveryDistanceKm");
    }

    /** A reservation of a scooter for a delivery, made in the shift {@code shiftId} (HE-33, BR5). */
    public static Booking reservation(
            long courierId,
            String scooterCode,
            String deliveryAddress,
            BigDecimal deliveryDistanceKm,
            long shiftId,
            Instant at) {
        return reservation(courierId, scooterCode, deliveryAddress, deliveryDistanceKm, shiftId, at, null);
    }

    /**
     * A reservation that holds the scooter until {@code until}, fixed now so that a later change of the
     * validity does not move it (HE-483, BR5).
     */
    public static Booking reservation(
            long courierId,
            String scooterCode,
            String deliveryAddress,
            BigDecimal deliveryDistanceKm,
            long shiftId,
            Instant at,
            Instant until) {
        return new Booking(
                null,
                courierId,
                scooterCode,
                BookingStatus.RESERVED,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                at,
                null,
                null,
                null,
                null,
                null,
                null,
                until);
    }

    /** A use started right away, without a reservation (HE-32). */
    public static Booking startUse(
            long courierId,
            String scooterCode,
            String deliveryAddress,
            BigDecimal deliveryDistanceKm,
            long shiftId,
            Instant at) {
        return new Booking(
                null,
                courierId,
                scooterCode,
                BookingStatus.IN_USE,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                null,
                at);
    }

    /**
     * The reservation becomes a use, for the delivery it was made for, in the shift the use starts in
     * (HE-32, BR5).
     *
     * @throws IllegalStateException if the booking is not a reservation
     */
    public Booking startUse(long currentShiftId, Instant at) {
        if (status != BookingStatus.RESERVED) {
            throw new IllegalStateException("Booking " + id + " is " + status + ", not a reservation");
        }
        return new Booking(
                id,
                courierId,
                scooterCode,
                BookingStatus.IN_USE,
                deliveryAddress,
                deliveryDistanceKm,
                currentShiftId,
                reservedAt,
                at,
                endedAt,
                overtimeCharge,
                faultCode,
                problem,
                lowBatteryAt,
                reservedUntil);
    }

    /**
     * The reservation expires: it no longer holds the scooter (HE-33, BR5).
     *
     * @throws IllegalStateException if the booking is not a reservation
     */
    public Booking expire() {
        if (status != BookingStatus.RESERVED) {
            throw new IllegalStateException("Booking " + id + " is " + status + ", not a reservation");
        }
        return new Booking(
                id,
                courierId,
                scooterCode,
                BookingStatus.EXPIRED,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                endedAt,
                overtimeCharge,
                faultCode,
                problem,
                lowBatteryAt,
                reservedUntil);
    }

    /**
     * The courier cancels the reservation: it no longer holds the scooter (HE-38, BR5). Whether the
     * reservation is still valid is checked by the use case, which knows the validity.
     *
     * @throws IllegalStateException if the booking is not a reservation
     */
    public Booking cancel() {
        if (status != BookingStatus.RESERVED) {
            throw new IllegalStateException("Booking " + id + " is " + status + ", not a reservation");
        }
        return new Booking(
                id,
                courierId,
                scooterCode,
                BookingStatus.CANCELLED,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                endedAt,
                overtimeCharge,
                faultCode,
                problem,
                lowBatteryAt,
                reservedUntil);
    }

    /** Whether the booking still holds its scooter (BR4). */
    public boolean isActive() {
        return status.isActive();
    }

    public boolean isReservationOf(String code) {
        return status == BookingStatus.RESERVED && scooterCode.equals(code);
    }

    /** The same booking with the id it was stored with. */
    public Booking withId(long newId) {
        return new Booking(
                newId,
                courierId,
                scooterCode,
                status,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                endedAt,
                overtimeCharge,
                faultCode,
                problem,
                lowBatteryAt,
                reservedUntil);
    }

    /**
     * The scooter reports a fault during the use: it is kept until the use ends (HE-197, BR8).
     *
     * @throws IllegalStateException if the booking is not a use in progress
     */
    public Booking reportFault(String fault) {
        if (status != BookingStatus.IN_USE) {
            throw new IllegalStateException("Booking " + id + " is " + status + ", not a use in progress");
        }
        Objects.requireNonNull(fault, "fault");
        return new Booking(
                id,
                courierId,
                scooterCode,
                status,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                endedAt,
                overtimeCharge,
                fault,
                problem,
                lowBatteryAt,
                reservedUntil);
    }

    /**
     * The courier reports a problem with the scooter during the use: it is kept, without the spaces
     * around it, until the use ends (HE-201, BR8). A new report replaces the previous one.
     *
     * @throws IllegalStateException    if the booking is not a use in progress
     * @throws IllegalArgumentException if the problem is blank or longer than {@link #MAX_PROBLEM_LENGTH}
     */
    public Booking reportProblem(String description) {
        if (status != BookingStatus.IN_USE) {
            throw new IllegalStateException("Booking " + id + " is " + status + ", not a use in progress");
        }
        String reported = Objects.requireNonNull(description, "description").strip();
        if (reported.isEmpty() || reported.length() > MAX_PROBLEM_LENGTH) {
            throw new IllegalArgumentException(
                    "A problem has 1 to " + MAX_PROBLEM_LENGTH + " characters and is not blank");
        }
        return new Booking(
                id,
                courierId,
                scooterCode,
                status,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                endedAt,
                overtimeCharge,
                faultCode,
                reported,
                lowBatteryAt,
                reservedUntil);
    }

    /**
     * The battery of the use reaches the low-battery alert level (HE-199, BR8): the courier is alerted
     * once per use, so a use already alerted keeps the time of its first alert.
     *
     * @throws IllegalStateException if the booking is not a use in progress
     */
    public Booking alertLowBattery(Instant at) {
        if (status != BookingStatus.IN_USE) {
            throw new IllegalStateException("Booking " + id + " is " + status + ", not a use in progress");
        }
        Objects.requireNonNull(at, "at");
        if (hasLowBatteryAlert()) {
            return this;
        }
        return new Booking(
                id,
                courierId,
                scooterCode,
                status,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                endedAt,
                overtimeCharge,
                faultCode,
                problem,
                at,
                reservedUntil);
    }

    /** Whether the courier was alerted that the battery of the use is low (HE-199, BR8). */
    public boolean hasLowBatteryAlert() {
        return lowBatteryAt != null;
    }

    /**
     * The courier ends the use (HE-34); the chain is charged {@code charge} for its overtime (BR7).
     *
     * @throws IllegalStateException if the booking is not a use in progress
     */
    public Booking end(Instant at, BigDecimal charge) {
        if (status != BookingStatus.IN_USE) {
            throw new IllegalStateException("Booking " + id + " is " + status + ", not a use in progress");
        }
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(charge, "charge");
        return new Booking(
                id,
                courierId,
                scooterCode,
                BookingStatus.ENDED,
                deliveryAddress,
                deliveryDistanceKm,
                shiftId,
                reservedAt,
                startedAt,
                at,
                charge,
                faultCode,
                problem,
                lowBatteryAt,
                reservedUntil);
    }
}
