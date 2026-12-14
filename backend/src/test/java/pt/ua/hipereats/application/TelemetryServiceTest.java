package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.RecordTelemetryUseCase.Result;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.application.port.out.UseDistanceRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

class TelemetryServiceTest {

    private static final OffsetDateTime T0 = OffsetDateTime.parse("2026-11-25T19:40:00Z");

    /** In-memory fake of the outbound port. */
    private static class FakeTelemetryRepository implements TelemetryRepository {
        final Map<String, TelemetryReading> latest = new HashMap<>();

        @Override
        public Optional<TelemetryReading> findLatest(String scooterCode) {
            return Optional.ofNullable(latest.get(scooterCode));
        }

        @Override
        public void saveLatest(TelemetryReading reading) {
            latest.put(reading.scooterCode(), reading);
        }
    }

    /** In-memory fake of the bookings: only the uses in progress matter to the telemetry. */
    private static class FakeBookingRepository implements BookingRepository {
        final Map<Long, Booking> stored = new HashMap<>();

        @Override
        public Optional<Booking> findActiveByCourier(long courierId) {
            return Optional.empty();
        }

        @Override
        public Optional<Booking> findById(long id) {
            return Optional.ofNullable(stored.get(id));
        }

        @Override
        public Optional<Booking> findByIdAgain(long id) {
            return findById(id);
        }

        @Override
        public List<Booking> findReservations() {
            return List.of();
        }

        @Override
        public Optional<Booking> findInUseByScooter(String scooterCode) {
            return stored.values().stream()
                    .filter(booking -> booking.status() == BookingStatus.IN_USE)
                    .filter(booking -> booking.scooterCode().equals(scooterCode))
                    .findFirst();
        }

        @Override
        public Booking save(Booking booking) {
            long id = booking.id() == null ? stored.size() + 1 : booking.id();
            Booking saved = booking.withId(id);
            stored.put(id, saved);
            return saved;
        }
    }

    /** In-memory fake of the kilometres each use has covered. */
    private static class FakeUseDistanceRepository implements UseDistanceRepository {
        final Map<Long, BigDecimal> totals = new HashMap<>();

        @Override
        public BigDecimal distanceOf(long bookingId) {
            return totals.getOrDefault(bookingId, BigDecimal.ZERO);
        }

        @Override
        public void add(long bookingId, BigDecimal kilometres) {
            totals.merge(bookingId, kilometres, BigDecimal::add);
        }
    }

    private final List<String> reportedFaults = new ArrayList<>();
    private boolean faultHandlingFails;
    private final List<String> batteryReadings = new ArrayList<>();
    private boolean alertHandlingFails;
    private final FakeTelemetryRepository repository = new FakeTelemetryRepository();
    private final FakeBookingRepository bookings = new FakeBookingRepository();
    private final FakeUseDistanceRepository distances = new FakeUseDistanceRepository();
    private static final Duration MAX_FUTURE_SKEW = Duration.ofSeconds(30);
    private final Clock clock = Clock.fixed(T0.toInstant(), ZoneId.of("Europe/Lisbon"));
    private final TelemetryService service = new TelemetryService(
            repository,
            bookings,
            distances,
            (scooterCode, fault, reportedAt) -> {
                reportedFaults.add(scooterCode + " " + fault + " " + reportedAt);
                if (faultHandlingFails) {
                    throw new IllegalStateException("database down");
                }
            },
            (scooterCode, batteryPercent, readAt) -> {
                batteryReadings.add(scooterCode + " " + batteryPercent + " " + readAt);
                if (alertHandlingFails) {
                    throw new IllegalStateException("database down");
                }
            },
            clock,
            MAX_FUTURE_SKEW);

    /** 0.001 degrees of latitude is about 111.2 m, that is 0.111 km. */
    private static final String ONE_MILLIDEGREE_IN_KM = "0.111";

    private static TelemetryReading reading(String code, int secondsAfterT0, int battery) {
        return new TelemetryReading(code, T0.plusSeconds(secondsAfterT0), battery, 40.64, -8.65, true, null);
    }

    private static TelemetryReading at(String code, int secondsAfterT0, double latitude) {
        return new TelemetryReading(code, T0.plusSeconds(secondsAfterT0), 80, latitude, -8.65, true, null);
    }

    /** A use in progress of the scooter, started at {@code startedAt} (HE-32). */
    private void useInProgress(long id, String scooterCode, OffsetDateTime startedAt) {
        bookings.save(new Booking(
                id,
                3L,
                scooterCode,
                BookingStatus.IN_USE,
                "Rua Direita 10",
                BigDecimal.ONE,
                9L,
                null,
                startedAt.toInstant()));
    }

    @Test
    void whenFirstReadingOfAScooter_thenItIsRecorded() {
        Result result = service.record(reading("AV-01", 0, 80));

        assertThat(result).isEqualTo(Result.RECORDED);
        assertThat(service.latestFor("AV-01")).contains(reading("AV-01", 0, 80));
    }

    @Test
    void whenNewerReadingArrives_thenItReplacesThePrevious() {
        service.record(reading("AV-01", 0, 80));

        Result result = service.record(reading("AV-01", 5, 76));

        assertThat(result).isEqualTo(Result.RECORDED);
        assertThat(service.latestFor("AV-01"))
                .get()
                .extracting(TelemetryReading::batteryPercent)
                .isEqualTo(76);
    }

    @Test
    void whenOlderReadingArrivesLate_thenItIsIgnored() {
        service.record(reading("AV-01", 5, 76));

        Result result = service.record(reading("AV-01", 0, 80));

        assertThat(result).isEqualTo(Result.IGNORED_STALE);
        assertThat(service.latestFor("AV-01"))
                .get()
                .extracting(TelemetryReading::batteryPercent)
                .isEqualTo(76);
    }

    @Test
    void whenSameReadingArrivesTwice_thenTheDuplicateIsIgnored() {
        service.record(reading("AV-01", 0, 80));

        Result result = service.record(reading("AV-01", 0, 80));

        assertThat(result).isEqualTo(Result.IGNORED_STALE);
    }

    @Test
    void whenReadingsOfDifferentScooters_thenEachKeepsItsOwnState() {
        service.record(reading("AV-01", 5, 76));

        Result result = service.record(reading("AV-02", 0, 40));

        assertThat(result).isEqualTo(Result.RECORDED);
        assertThat(service.latestFor("AV-01"))
                .get()
                .extracting(TelemetryReading::batteryPercent)
                .isEqualTo(76);
        assertThat(service.latestFor("AV-02"))
                .get()
                .extracting(TelemetryReading::batteryPercent)
                .isEqualTo(40);
    }

    @Test
    void whenReadingIsAheadOfTheClockWithinTheTolerance_thenItIsRecorded() {
        Result result = service.record(reading("AV-01", 30, 76));

        assertThat(result).isEqualTo(Result.RECORDED);
    }

    @Test
    void whenReadingIsAheadOfTheClockBeyondTheTolerance_thenItIsIgnored() {
        Result result = service.record(reading("AV-01", 31, 76));

        assertThat(result).isEqualTo(Result.IGNORED_FUTURE);
        assertThat(service.latestFor("AV-01")).isEmpty();
    }

    @Test
    void whenAReadingFromTheFutureWasIgnored_thenLaterValidReadingsStillUpdateTheState() {
        service.record(new TelemetryReading("AV-01", T0.plusYears(10), 80, 40.64, -8.65, true, null));

        Result result = service.record(reading("AV-01", 0, 10));

        assertThat(result).isEqualTo(Result.RECORDED);
        assertThat(service.latestFor("AV-01"))
                .get()
                .extracting(TelemetryReading::batteryPercent)
                .isEqualTo(10);
    }

    @Test
    void whenScooterHasNotReported_thenNoTelemetry() {
        assertThat(service.latestFor("AV-01")).isEmpty();
    }

    private static TelemetryReading faultyReading(int secondsAfterT0) {
        return new TelemetryReading("AV-01", T0.plusSeconds(secondsAfterT0), 80, 40.64, -8.65, true, "BRAKE_FAULT");
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: the fault of a reading is handed over with its scooter and the time of the reading")
    void whenAReadingHasAFault_thenTheFaultIsReported() {
        service.record(faultyReading(5));

        assertThat(reportedFaults).containsExactly("AV-01 BRAKE_FAULT 2026-11-25T19:40:05Z");
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: a reading without a fault reports none")
    void whenAReadingHasNoFault_thenNoFaultIsReported() {
        service.record(reading("AV-01", 0, 80));

        assertThat(reportedFaults).isEmpty();
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: an old or future reading with a fault is ignored, also its fault")
    void whenAnIgnoredReadingHasAFault_thenNoFaultIsReported() {
        service.record(reading("AV-01", 5, 80));

        service.record(faultyReading(0));
        service.record(faultyReading(31));

        assertThat(reportedFaults).isEmpty();
    }

    @Test
    @Requirement("HE-197")
    void whenTheFaultCannotBeHandled_thenTheReadingIsStillRecordedAndTheNextOneTriesAgain() {
        faultHandlingFails = true;

        Result first = service.record(faultyReading(0));
        Result second = service.record(faultyReading(5));

        assertThat(first).isEqualTo(Result.RECORDED);
        assertThat(second).isEqualTo(Result.RECORDED);
        assertThat(reportedFaults).hasSize(2);
    }

    @Test
    @Requirement("HE-199")
    @DisplayName("BR8: the battery of a recorded reading is handed over for the low-battery alert")
    void whenAReadingIsRecorded_thenItsBatteryIsCheckedForTheLowBatteryAlert() {
        service.record(reading("AV-01", 5, 15));

        assertThat(batteryReadings).containsExactly("AV-01 15 2026-11-25T19:40:05Z");
    }

    @Test
    @Requirement("HE-199")
    @DisplayName("BR8: an old or future reading does not raise the low-battery alert")
    void whenAReadingIsIgnored_thenItsBatteryIsNotChecked() {
        service.record(reading("AV-01", 5, 80));
        batteryReadings.clear();

        service.record(reading("AV-01", 0, 15));
        service.record(reading("AV-01", 31, 15));

        assertThat(batteryReadings).isEmpty();
    }

    @Test
    @Requirement("HE-199")
    void whenTheLowBatteryAlertCannotBeHandled_thenTheReadingIsStillRecorded() {
        alertHandlingFails = true;

        Result result = service.record(reading("AV-01", 0, 15));

        assertThat(result).isEqualTo(Result.RECORDED);
        assertThat(service.latestFor("AV-01")).isPresent();
    }

    @Test
    @Requirement("HE-198")
    void whenAUseIsInProgress_thenTheDistanceBetweenConsecutiveReadingsIsAddedToTheUse() {
        useInProgress(7L, "AV-01", T0);

        service.record(at("AV-01", 0, 40.640));
        service.record(at("AV-01", 10, 40.641));
        service.record(at("AV-01", 20, 40.642));

        assertThat(distances.distanceOf(7L)).isEqualByComparingTo("0.222");
    }

    @Test
    @Requirement("HE-198")
    void whenTheScooterIsNotInUse_thenItsReadingsAddNoDistance() {
        service.record(at("AV-01", 0, 40.640));
        service.record(at("AV-01", 30, 40.641));

        assertThat(distances.totals).isEmpty();
    }

    @Test
    @Requirement("HE-198")
    void whenThePreviousReadingWasBeforeTheUseStarted_thenTheirDistanceIsNotCounted() {
        useInProgress(7L, "AV-01", T0.plusSeconds(20));

        service.record(at("AV-01", 0, 40.640));
        service.record(at("AV-01", 30, 40.641));

        assertThat(distances.totals).isEmpty();
    }

    @Test
    @Requirement("HE-198")
    void whenAStaleReadingArrives_thenItAddsNoDistance() {
        useInProgress(7L, "AV-01", T0);
        service.record(at("AV-01", 30, 40.640));

        Result result = service.record(at("AV-01", 0, 40.641));

        assertThat(result).isEqualTo(Result.IGNORED_STALE);
        assertThat(distances.totals).isEmpty();
    }

    @Test
    @Requirement("HE-198")
    void whenTheScooterHasNotMoved_thenTheUseCoversZeroKilometres() {
        useInProgress(7L, "AV-01", T0);

        service.record(at("AV-01", 0, 40.640));
        service.record(at("AV-01", 30, 40.640));

        assertThat(distances.distanceOf(7L)).isZero();
    }

    @Test
    @Requirement("HE-198")
    void whenAUseStartsBeforeMidnightAndEndsAfter_thenTheDistanceStaysOnTheUseOfTheDayItStarted() {
        OffsetDateTime startedAt = OffsetDateTime.parse("2026-11-25T23:55:00Z");
        useInProgress(7L, "AV-01", startedAt);
        Clock afterMidnight = Clock.fixed(Instant.parse("2026-11-26T00:05:00Z"), ZoneId.of("Europe/Lisbon"));
        TelemetryService overMidnight = new TelemetryService(
                repository,
                bookings,
                distances,
                (scooterCode, fault, reportedAt) -> {},
                (scooterCode, batteryPercent, readAt) -> {},
                afterMidnight,
                MAX_FUTURE_SKEW);

        overMidnight.record(new TelemetryReading(
                "AV-01", OffsetDateTime.parse("2026-11-25T23:58:00Z"), 80, 40.640, -8.65, true, null));
        overMidnight.record(new TelemetryReading(
                "AV-01", OffsetDateTime.parse("2026-11-26T00:05:00Z"), 80, 40.641, -8.65, true, null));

        assertThat(distances.distanceOf(7L)).isEqualByComparingTo(ONE_MILLIDEGREE_IN_KM);
        assertThat(distances.totals).containsOnlyKeys(7L);
        assertThat(bookings.findById(7L)).get().extracting(Booking::startedAt).isEqualTo(startedAt.toInstant());
    }
}
