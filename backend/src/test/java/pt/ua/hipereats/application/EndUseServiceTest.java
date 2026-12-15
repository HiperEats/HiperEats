package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.FakePaymentGateway;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.ChargeAtStore;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.StoreLocation;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingRefusedException;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.booking.OvertimeRule;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.ChargeStatus;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.LowBatteryRule;
import pt.ua.hipereats.domain.fleet.ParkingAreaRule;
import pt.ua.hipereats.domain.fleet.Positions;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.PeakWindow;
import pt.ua.hipereats.domain.maintenance.SlaRule;
import pt.ua.hipereats.domain.maintenance.TicketReason;
import pt.ua.hipereats.domain.maintenance.TicketStatus;
import pt.ua.hipereats.domain.shift.Shift;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

/** A courier ends their use of a scooter at its store (HE-34). The ports are in-memory fakes. */
class EndUseServiceTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private static final String RITA = "rita@example.test";
    private static final String RUI = "rui@example.test";
    private static final long RITA_ID = 1L;
    private static final long RUI_ID = 2L;
    private static final long AVEIRO = 10L;
    private static final long ILHAVO = 20L;
    private static final GeoPosition AVEIRO_POSITION = new GeoPosition(40.6405, -8.6538);
    private static final GeoPosition ILHAVO_POSITION = new GeoPosition(40.6005, -8.6669);
    private static final long SHIFT_ID = 99L;
    private static final long USE_ID = 7L;

    private final Map<String, UserAccount> accounts = new HashMap<>();
    private final Map<String, Scooter> scooters = new HashMap<>();
    private final Map<Long, Booking> bookings = new HashMap<>();
    private final List<Shift> shifts = new ArrayList<>();
    private final List<StoreLocation> stores = new ArrayList<>();
    private final Map<String, TelemetryReading> telemetry = new HashMap<>();
    private final List<MaintenanceTicket> tickets = new ArrayList<>();
    private final Map<Long, Charge> charges = new HashMap<>();
    private final FakePaymentGateway payments = new FakePaymentGateway();
    private Instant now = at("19:40");

    EndUseServiceTest() {
        accounts.put(RITA, new UserAccount(RITA_ID, RITA, "Rita", Role.COURIER, AVEIRO, true, null));
        accounts.put(RUI, new UserAccount(RUI_ID, RUI, "Rui", Role.COURIER, AVEIRO, true, null));
        stores.add(new StoreLocation(AVEIRO, "Aveiro", AVEIRO_POSITION));
        stores.add(new StoreLocation(ILHAVO, "Ílhavo", ILHAVO_POSITION));
        shifts.add(new Shift(SHIFT_ID, RITA_ID, at("18:00"), at("22:00")));
        scooters.put("AV-01", new Scooter("AV-01", ScooterType.STANDARD, ScooterState.IN_USE, AVEIRO));
        bookings.put(USE_ID, useStartedAt(at("19:00")));
        lockedAt(Positions.north(AVEIRO_POSITION, 10), 60);
    }

    private static Instant at(String time) {
        return TODAY.atTime(LocalTime.parse(time)).atZone(LISBON).toInstant();
    }

    private static Booking useStartedAt(Instant startedAt) {
        return new Booking(
                USE_ID,
                RITA_ID,
                "AV-01",
                BookingStatus.IN_USE,
                "Rua Direita 10, Aveiro",
                BigDecimal.ONE,
                SHIFT_ID,
                null,
                startedAt);
    }

    private static TelemetryReading reading(
            Instant at, GeoPosition position, int battery, boolean locked, String fault) {
        return new TelemetryReading(
                "AV-01",
                at.atOffset(ZoneOffset.UTC),
                battery,
                position.latitude(),
                position.longitude(),
                locked,
                fault);
    }

    private void lockedAt(GeoPosition position, int battery) {
        telemetry.put("AV-01", reading(now.minusSeconds(5), position, battery, true, null));
    }

    /** The use as the platform keeps it after the scooter reported a fault (HE-197). */
    private void faultDuringTheUse(String fault) {
        bookings.put(USE_ID, bookings.get(USE_ID).reportFault(fault));
    }

    private EndUseService service() {
        UserAccountRepository accountRepository = new UserAccountRepositoryStub(accounts);
        BookingRepository bookingRepository = new BookingRepository() {
            @Override
            public Optional<Booking> findActiveByCourier(long courierId) {
                return bookings.values().stream()
                        .filter(b -> b.courierId() == courierId && b.isActive())
                        .findFirst();
            }

            @Override
            public Optional<Booking> findById(long id) {
                return Optional.ofNullable(bookings.get(id));
            }

            @Override
            public Optional<Booking> findByIdAgain(long id) {
                return findById(id);
            }

            @Override
            public Optional<Booking> findInUseByScooter(String scooterCode) {
                return Optional.empty();
            }

            @Override
            public List<Booking> findReservations() {
                return bookings.values().stream()
                        .filter(b -> b.status() == BookingStatus.RESERVED)
                        .toList();
            }

            @Override
            public Booking save(Booking booking) {
                bookings.put(booking.id(), booking);
                return booking;
            }
        };
        ScooterRepository scooterRepository = new ScooterRepositoryStub(scooters);
        ChargeRepository chargeRepository = new ChargeRepository() {
            @Override
            public Charge save(Charge charge) {
                long id = charge.id() == null ? charges.size() + 1L : charge.id();
                Charge saved = charge.withId(id);
                charges.put(id, saved);
                return saved;
            }

            @Override
            public List<ChargeAtStore> findAllNewestFirst() {
                return charges.values().stream()
                        .sorted(Comparator.comparing(Charge::createdAt).reversed())
                        .map(charge -> new ChargeAtStore(charge, "AV-01", "Aveiro"))
                        .toList();
            }

            @Override
            public List<Charge> findAllPending() {
                return charges.values().stream()
                        .filter(charge -> charge.status() == ChargeStatus.PENDING)
                        .toList();
            }
        };
        return new EndUseService(
                accountRepository,
                bookingRepository,
                scooterRepository,
                (courierId, from, to) -> shifts.stream()
                        .filter(s -> s.courierId() == courierId
                                && !s.startsAt().isBefore(from)
                                && s.startsAt().isBefore(to))
                        .toList(),
                () -> List.copyOf(stores),
                new TelemetryRepository() {
                    @Override
                    public Optional<TelemetryReading> findLatest(String code) {
                        return Optional.ofNullable(telemetry.get(code));
                    }

                    @Override
                    public void saveLatest(TelemetryReading reading) {
                        telemetry.put(reading.scooterCode(), reading);
                    }
                },
                new MaintenanceTicketRepository() {
                    @Override
                    public MaintenanceTicket save(MaintenanceTicket ticket) {
                        MaintenanceTicket saved = ticket.withId(tickets.size() + 1L);
                        tickets.add(saved);
                        return saved;
                    }

                    @Override
                    public Optional<MaintenanceTicket> findById(long id) {
                        return tickets.stream().filter(t -> t.id() == id).findFirst();
                    }

                    @Override
                    public Optional<MaintenanceTicket> findAndLock(long id) {
                        return findById(id);
                    }
                },
                new ParkingAreaRule(50),
                new OvertimeRule(
                        Duration.ofHours(4), Duration.ofMinutes(15), Duration.ofMinutes(15), new BigDecimal("2.00")),
                new LowBatteryRule(15),
                new SlaRule(
                        List.of(PeakWindow.parse("11:30-14:30"), PeakWindow.parse("19:00-22:00")),
                        Duration.ofHours(2),
                        Duration.ofHours(8),
                        LISBON),
                Clock.fixed(now, LISBON),
                TransactionOperations.withoutTransaction(),
                chargeRepository,
                payments);
    }

    private Booking endAsRita() {
        return service().end(RITA, USE_ID);
    }

    private void assertRefusedBy(String rule) {
        assertThatThrownBy(this::endAsRita)
                .isInstanceOfSatisfying(
                        BookingRefusedException.class, e -> assertThat(e.rule()).isEqualTo(rule));
        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.IN_USE);
        assertThat(bookings.get(USE_ID).status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(tickets).isEmpty();
    }

    @Test
    @Requirement("HE-34")
    void whenTheScooterIsLockedAtItsStore_thenTheUseEndsAndTheScooterIsAvailable() {
        Booking ended = endAsRita();

        assertThat(ended.status()).isEqualTo(BookingStatus.ENDED);
        assertThat(ended.endedAt()).isEqualTo(now);
        assertThat(ended.overtimeCharge()).isEqualByComparingTo("0.00");
        assertThat(bookings.get(USE_ID)).isEqualTo(ended);
        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.AVAILABLE);
        assertThat(tickets).isEmpty();
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR12: a scooter locked 50 m from its store ends the use")
    void whenTheScooterIsLockedAtTheEdgeOfTheParkingArea_thenTheUseEnds() {
        lockedAt(Positions.north(AVEIRO_POSITION, 50), 60);

        assertThat(endAsRita().status()).isEqualTo(BookingStatus.ENDED);
        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.AVAILABLE);
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR12: a scooter locked 51 m from its store cannot end the use")
    void whenTheScooterIsLockedJustOutsideTheParkingArea_thenTheEndIsRefused() {
        lockedAt(Positions.north(AVEIRO_POSITION, 51), 60);

        assertRefusedBy("BR12");
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR12: a use cannot end while the scooter is unlocked")
    void whenTheScooterReportsThatItIsUnlocked_thenTheEndIsRefused() {
        telemetry.put("AV-01", reading(now, Positions.north(AVEIRO_POSITION, 10), 60, false, null));

        assertRefusedBy("BR12");
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR12: a reading taken before the use started cannot end it")
    void whenTheLatestReadingIsFromBeforeTheUseStarted_thenTheEndIsRefused() {
        telemetry.put("AV-01", reading(at("18:59:59"), Positions.north(AVEIRO_POSITION, 10), 60, true, null));

        assertRefusedBy("BR12");
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR12: a reading taken when the use started cannot end it")
    void whenTheLatestReadingIsFromTheMomentTheUseStarted_thenTheEndIsRefused() {
        telemetry.put("AV-01", reading(at("19:00"), Positions.north(AVEIRO_POSITION, 10), 60, true, null));

        assertRefusedBy("BR12");
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR12: a use cannot end before the scooter reports where it is")
    void whenTheScooterHasNotReportedYet_thenTheEndIsRefused() {
        telemetry.clear();

        assertRefusedBy("BR12");
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR12: a use cannot end at a store without a position")
    void whenTheStoreOfTheScooterHasNoPosition_thenTheEndIsRefused() {
        stores.removeIf(store -> store.storeId() == AVEIRO);

        assertRefusedBy("BR12");
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR6: a use cannot end at another store")
    void whenTheScooterIsLockedAtAnotherStore_thenTheEndIsRefusedByBR6() {
        lockedAt(Positions.north(ILHAVO_POSITION, 10), 60);

        assertRefusedBy("BR6");
    }

    @ParameterizedTest(name = "{0} min of overtime: {1} EUR")
    @Requirement("HE-34")
    @CsvSource({"15, 0.00", "16, 2.00", "30, 2.00", "31, 4.00"})
    @DisplayName("BR7: overtime after the grace period is charged to the chain")
    void whenTheUseLastsBeyondTheMaximum_thenTheOvertimeIsCharged(long minutes, String charge) {
        shifts.set(0, new Shift(SHIFT_ID, RITA_ID, at("15:00"), at("23:00")));
        bookings.put(USE_ID, useStartedAt(now.minus(Duration.ofHours(4)).minus(Duration.ofMinutes(minutes))));

        assertThat(endAsRita().overtimeCharge()).isEqualByComparingTo(charge);
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR7: overtime counts from the end of the shift when it comes before the maximum use")
    void whenTheUseLastsBeyondTheEndOfTheShift_thenTheOvertimeCountsFromIt() {
        bookings.put(USE_ID, useStartedAt(at("21:00")));
        now = at("22:16");
        lockedAt(Positions.north(AVEIRO_POSITION, 10), 60);

        assertThat(endAsRita().overtimeCharge()).isEqualByComparingTo("2.00");
    }

    /** A use that lasts the maximum of 4 h and this many minutes more, in a shift that lasts past it. */
    private void useLastingBeyondTheMaximumBy(long minutes) {
        shifts.set(0, new Shift(SHIFT_ID, RITA_ID, at("15:00"), at("23:00")));
        bookings.put(USE_ID, useStartedAt(now.minus(Duration.ofHours(4)).minus(Duration.ofMinutes(minutes))));
    }

    @ParameterizedTest(name = "{0} min of overtime: a charge of {1} EUR is sent to the gateway and paid")
    @Requirement("HE-204")
    @CsvSource({"16, 2.00", "30, 2.00", "31, 4.00"})
    @DisplayName("BR7: the overtime after the grace period is sent to Stripe and recorded as paid")
    void whenTheOvertimeIsAfterTheGrace_thenItsChargeIsSentAndPaid(long minutes, String amount) {
        useLastingBeyondTheMaximumBy(minutes);

        endAsRita();

        assertThat(payments.requests()).singleElement().satisfies(sent -> {
            assertThat(sent.bookingId()).isEqualTo(USE_ID);
            assertThat(sent.amount()).isEqualByComparingTo(amount);
        });
        assertThat(charges.values()).singleElement().satisfies(charge -> {
            assertThat(charge.status()).isEqualTo(ChargeStatus.PAID);
            assertThat(charge.amount()).isEqualByComparingTo(amount);
            assertThat(charge.stripeReference()).isNotBlank();
        });
    }

    @Test
    @Requirement("HE-204")
    @DisplayName("BR7: overtime within the grace period creates no charge and sends nothing to Stripe")
    void whenTheOvertimeIsWithinTheGrace_thenNoChargeIsCreatedOrSent() {
        useLastingBeyondTheMaximumBy(15);

        endAsRita();

        assertThat(charges).isEmpty();
        assertThat(payments.requests()).isEmpty();
    }

    @Test
    @Requirement("HE-204")
    @DisplayName("Payments: a charge Stripe refuses stays FAILED, is not retried, and the use still ends")
    void whenStripeRefusesTheCharge_thenTheChargeIsFailedAndTheUseStillEnds() {
        payments.refuseCharges();
        useLastingBeyondTheMaximumBy(31);

        Booking ended = endAsRita();

        assertThat(ended.status()).isEqualTo(BookingStatus.ENDED);
        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.AVAILABLE);
        assertThat(charges.values()).singleElement().satisfies(charge -> {
            assertThat(charge.status()).isEqualTo(ChargeStatus.FAILED);
            assertThat(charge.amount()).isEqualByComparingTo("4.00");
        });
        assertThat(payments.requests()).hasSize(1);
    }

    @Test
    @Requirement("HE-204")
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("Payments: a charge that is not paid is logged with its charge and its use, to follow it up")
    void whenStripeRefusesTheCharge_thenTheRefusalIsLoggedWithTheChargeAndTheUse(CapturedOutput output) {
        payments.refuseCharges();
        useLastingBeyondTheMaximumBy(31);

        endAsRita();

        long chargeId = charges.values().iterator().next().id();
        assertThat(output).contains("Charge " + chargeId + " of use " + USE_ID, "Stripe refused the charge");
    }

    @Test
    @Requirement("HE-204")
    @DisplayName("Payments: a charge Stripe does not answer stays FAILED, is not retried, and the use still ends")
    void whenStripeDoesNotAnswer_thenTheChargeIsFailedAndTheUseStillEnds() {
        payments.doNotAnswer();
        useLastingBeyondTheMaximumBy(16);

        assertThat(endAsRita().status()).isEqualTo(BookingStatus.ENDED);
        assertThat(charges.values()).singleElement().satisfies(charge -> {
            assertThat(charge.status()).isEqualTo(ChargeStatus.FAILED);
            assertThat(charge.amount()).isEqualByComparingTo("2.00");
        });
        assertThat(payments.requests()).hasSize(1);
    }

    @ParameterizedTest(name = "battery {0} %: {1}")
    @Requirement("HE-34")
    @CsvSource({"16, AVAILABLE", "15, MAINTENANCE"})
    @DisplayName("BR8: a scooter returned at or below the alert level goes to maintenance")
    void whenTheUseEndsWithThisBattery_thenTheScooterIsInThisState(int battery, ScooterState state) {
        lockedAt(Positions.north(AVEIRO_POSITION, 10), battery);

        assertThat(endAsRita().status()).isEqualTo(BookingStatus.ENDED);
        assertThat(scooters.get("AV-01").state()).isEqualTo(state);
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR8: a use ended at the alert level opens a ticket for low battery")
    void whenTheUseEndsAtTheAlertLevel_thenAnOpenTicketForLowBatteryIsOpened() {
        lockedAt(Positions.north(AVEIRO_POSITION, 10), 15);

        endAsRita();

        assertThat(tickets).singleElement().satisfies(ticket -> {
            assertThat(ticket.scooterCode()).isEqualTo("AV-01");
            assertThat(ticket.reason()).isEqualTo(TicketReason.LOW_BATTERY);
            assertThat(ticket.status()).isEqualTo(TicketStatus.OPEN);
            assertThat(ticket.openedAt()).isEqualTo(now);
            assertThat(ticket.bookingId()).isEqualTo(USE_ID);
        });
    }

    @Test
    @Requirement("HE-199")
    @DisplayName("BR8: a use alerted for low battery sends the scooter to maintenance, whatever its last reading")
    void whenTheCourierWasAlertedOfLowBattery_thenTheScooterGoesToMaintenanceEvenIfItsLastReadingIsAbove() {
        bookings.put(USE_ID, bookings.get(USE_ID).alertLowBattery(at("19:30")));
        lockedAt(Positions.north(AVEIRO_POSITION, 10), 16);

        endAsRita();

        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.MAINTENANCE);
        assertThat(tickets)
                .singleElement()
                .satisfies(ticket -> assertThat(ticket.reason()).isEqualTo(TicketReason.LOW_BATTERY));
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR8: a fault reported during the use sends the scooter to maintenance when the use ends")
    void whenTheScooterReportedAFaultDuringTheUse_thenItGoesToMaintenanceWithATicketForTheFault() {
        faultDuringTheUse("BRAKE");

        endAsRita();

        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.MAINTENANCE);
        assertThat(tickets).singleElement().satisfies(ticket -> {
            assertThat(ticket.reason()).isEqualTo(TicketReason.FAULT);
            assertThat(ticket.faultCode()).isEqualTo("BRAKE");
        });
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR8: a fault reported in the latest reading also sends the scooter to maintenance")
    void whenTheLockedReadingReportsAFault_thenTheScooterGoesToMaintenance() {
        TelemetryReading faulty = reading(now, Positions.north(AVEIRO_POSITION, 10), 60, true, "BRAKE");
        telemetry.put("AV-01", faulty);

        endAsRita();

        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.MAINTENANCE);
        assertThat(tickets)
                .singleElement()
                .extracting(MaintenanceTicket::reason)
                .isEqualTo(TicketReason.FAULT);
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR8: low battery and a fault open one ticket, for the fault")
    void whenTheUseEndsWithLowBatteryAfterAFault_thenOneTicketIsOpenedForTheFault() {
        lockedAt(Positions.north(AVEIRO_POSITION, 10), 10);
        faultDuringTheUse("BRAKE");

        endAsRita();

        assertThat(tickets)
                .singleElement()
                .extracting(MaintenanceTicket::reason)
                .isEqualTo(TicketReason.FAULT);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: the deadline of a low-battery ticket counts from the end of the use")
    void whenAUseStartedAtPeakEndsOffPeakWithLowBattery_thenTheTicketIsDueEightHoursAfterTheEnd() {
        bookings.put(USE_ID, useStartedAt(at("21:30")));
        now = at("22:05");
        lockedAt(Positions.north(AVEIRO_POSITION, 10), 15);

        endAsRita();

        assertThat(tickets)
                .singleElement()
                .extracting(MaintenanceTicket::dueAt)
                .isEqualTo(TODAY.plusDays(1).atTime(6, 5).atZone(LISBON).toInstant());
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: the deadline of a fault ticket counts from the end of the use, not from the fault")
    void whenAUseEndsAtPeakAfterAFault_thenTheTicketIsDueTwoHoursAfterTheEnd() {
        faultDuringTheUse("BRAKE");

        endAsRita();

        assertThat(tickets).singleElement().extracting(MaintenanceTicket::dueAt).isEqualTo(at("21:40"));
    }

    @Test
    @Requirement("HE-34")
    void whenAnotherCourierEndsTheUse_thenItIsForbiddenAndTheScooterIsStillInUse() {
        assertThatThrownBy(() -> service().end(RUI, USE_ID)).isInstanceOf(BookingOfAnotherCourierException.class);

        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.IN_USE);
        assertThat(bookings.get(USE_ID).status()).isEqualTo(BookingStatus.IN_USE);
    }

    @Test
    @Requirement("HE-34")
    void whenTheUseDoesNotExist_thenThereIsNoActiveUse() {
        assertThatThrownBy(() -> service().end(RITA, 404L)).isInstanceOf(NoActiveUseException.class);
    }

    @Test
    @Requirement("HE-34")
    void whenTheUseHasAlreadyEnded_thenThereIsNoActiveUse() {
        endAsRita();

        assertThatThrownBy(this::endAsRita).isInstanceOf(NoActiveUseException.class);
    }

    @Test
    @Requirement("HE-34")
    void whenTheBookingIsAReservation_thenThereIsNoActiveUse() {
        bookings.put(
                USE_ID,
                new Booking(
                        USE_ID,
                        RITA_ID,
                        "AV-01",
                        BookingStatus.RESERVED,
                        "Rua Direita 10, Aveiro",
                        BigDecimal.ONE,
                        SHIFT_ID,
                        at("19:30"),
                        null));

        assertThatThrownBy(this::endAsRita).isInstanceOf(NoActiveUseException.class);
    }

    @Test
    @Requirement("HE-34")
    void whenTheCourierHasAUseInProgress_thenItIsTheirActiveBooking() {
        assertThat(service().findActive(RITA)).contains(bookings.get(USE_ID));
    }

    @Test
    @Requirement("HE-34")
    void whenTheCourierHasNoBooking_thenTheyHaveNoActiveBooking() {
        assertThat(service().findActive(RUI)).isEmpty();
    }

    // HE-201: the courier reports a problem with the scooter of their use.

    private Booking reportAsRita(String problem) {
        return service().report(RITA, USE_ID, problem);
    }

    @Test
    @Requirement("HE-201")
    @DisplayName("BR8: a problem the courier reports is kept on the use, and the scooter stays in use until it ends")
    void whenTheCourierReportsAProblem_thenTheUseKeepsItAndTheScooterIsStillInUse() {
        Booking reported = reportAsRita("The brakes are loose");

        assertThat(reported.problem()).isEqualTo("The brakes are loose");
        assertThat(bookings.get(USE_ID).problem()).isEqualTo("The brakes are loose");
        assertThat(bookings.get(USE_ID).status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.IN_USE);
        assertThat(tickets).isEmpty();
    }

    @Test
    @Requirement("HE-201")
    @DisplayName(
            "BR8: a use with a problem reported by the courier ends with the scooter in maintenance and a ticket for it")
    void whenAUseWithAReportedProblemEnds_thenTheScooterGoesToMaintenanceWithATicketForTheProblem() {
        reportAsRita("The brakes are loose");

        endAsRita();

        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.MAINTENANCE);
        assertThat(tickets).singleElement().satisfies(ticket -> {
            assertThat(ticket.reason()).isEqualTo(TicketReason.COURIER_REPORT);
            assertThat(ticket.description()).isEqualTo("The brakes are loose");
            assertThat(ticket.bookingId()).isEqualTo(USE_ID);
            assertThat(ticket.status()).isEqualTo(TicketStatus.OPEN);
        });
    }

    @Test
    @Requirement("HE-201")
    @DisplayName("BR9: the ticket of a problem reported by the courier is due 2 h after a use that ends at peak")
    void whenAUseWithAReportedProblemEndsAtPeak_thenTheTicketIsDueTwoHoursAfterTheEnd() {
        reportAsRita("The brakes are loose");

        endAsRita();

        assertThat(tickets).singleElement().extracting(MaintenanceTicket::dueAt).isEqualTo(at("21:40"));
    }

    /** Assumption: what the courier wrote is the most specific reason, so one ticket opens for it. */
    @Test
    @Requirement("HE-201")
    @DisplayName("BR8: a reported problem, a fault and low battery open one ticket, for the courier's report")
    void whenTheCourierReportedAProblemAndTheScooterAFaultWithLowBattery_thenOneTicketIsOpenedForTheReport() {
        reportAsRita("The brakes are loose");
        faultDuringTheUse("BRAKE");
        lockedAt(Positions.north(AVEIRO_POSITION, 10), 10);

        endAsRita();

        assertThat(tickets)
                .singleElement()
                .extracting(MaintenanceTicket::reason)
                .isEqualTo(TicketReason.COURIER_REPORT);
    }

    @Test
    @Requirement("HE-201")
    @DisplayName("BR11: a reported problem charges nothing, to the courier or to the chain")
    void whenAUseWithAReportedProblemEndsWithinTime_thenNothingIsCharged() {
        reportAsRita("The brakes are loose");

        Booking ended = endAsRita();

        assertThat(ended.overtimeCharge()).isEqualByComparingTo("0.00");
        assertThat(charges).isEmpty();
        assertThat(payments.requests()).isEmpty();
    }

    @Test
    @Requirement("HE-201")
    void whenAnotherCourierReportsAProblem_thenItIsForbiddenAndNothingIsKept() {
        assertThatThrownBy(() -> service().report(RUI, USE_ID, "The brakes are loose"))
                .isInstanceOf(BookingOfAnotherCourierException.class);

        assertThat(bookings.get(USE_ID).problem()).isNull();
    }

    @Test
    @Requirement("HE-201")
    void whenTheUseHasEnded_thenTheReportIsRefusedAsNotInProgress() {
        endAsRita();

        assertThatThrownBy(() -> reportAsRita("The brakes are loose")).isInstanceOf(UseNotInProgressException.class);
        assertThat(bookings.get(USE_ID).problem()).isNull();
    }

    @Test
    @Requirement("HE-201")
    void whenTheBookingIsAReservation_thenTheReportIsRefusedAsNotInProgress() {
        bookings.put(
                USE_ID,
                new Booking(
                        USE_ID,
                        RITA_ID,
                        "AV-01",
                        BookingStatus.RESERVED,
                        "Rua Direita 10, Aveiro",
                        BigDecimal.ONE,
                        SHIFT_ID,
                        at("19:30"),
                        null));

        assertThatThrownBy(() -> reportAsRita("The brakes are loose")).isInstanceOf(UseNotInProgressException.class);
    }

    @Test
    @Requirement("HE-201")
    void whenTheUseDoesNotExist_thenTheReportFindsNoUse() {
        assertThatThrownBy(() -> service().report(RITA, 404L, "The brakes are loose"))
                .isInstanceOf(NoActiveUseException.class);
    }

    @Test
    @Requirement("HE-201")
    void whenTheProblemIsBlank_thenItIsRefusedAndNothingIsKept() {
        assertThatThrownBy(() -> reportAsRita("  ")).isInstanceOf(IllegalArgumentException.class);

        assertThat(bookings.get(USE_ID).problem()).isNull();
    }

    /** The accounts by email; only the look-up by email is used. */
    private record UserAccountRepositoryStub(Map<String, UserAccount> byEmail) implements UserAccountRepository {
        @Override
        public Optional<UserAccount> findByEmail(String email) {
            return Optional.ofNullable(byEmail.get(email));
        }

        @Override
        public Optional<UserAccount> findById(long id) {
            return byEmail.values().stream().filter(a -> a.id() == id).findFirst();
        }

        @Override
        public UserAccount save(UserAccount account) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<UserAccount> lockActiveAdmins() {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<UserAccount> findAll() {
            return List.copyOf(byEmail.values());
        }

        @Override
        public boolean anyAdmin() {
            return false;
        }
    }

    /** The scooters by code; a change of state must start from the stored state. */
    private record ScooterRepositoryStub(Map<String, Scooter> byCode) implements ScooterRepository {
        @Override
        public void add(Scooter scooter) {
            byCode.put(scooter.code(), scooter);
        }

        @Override
        public Optional<Scooter> findByCode(String code) {
            return Optional.ofNullable(byCode.get(code));
        }

        @Override
        public List<Scooter> findByStore(long storeId) {
            return byCode.values().stream().filter(s -> s.storeId() == storeId).toList();
        }

        @Override
        public List<Scooter> findByStoreAndState(long storeId, ScooterState state) {
            return findByStore(storeId).stream().filter(s -> s.state() == state).toList();
        }

        @Override
        public Optional<Scooter> findAndLock(String code) {
            return findByCode(code);
        }

        @Override
        public void update(Scooter scooter, ScooterState from) {
            if (byCode.get(scooter.code()).state() != from) {
                throw new IllegalStateException("not " + from);
            }
            byCode.put(scooter.code(), scooter);
        }
    }
}
