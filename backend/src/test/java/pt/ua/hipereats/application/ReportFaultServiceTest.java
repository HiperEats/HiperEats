package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.EnumSource.Mode;
import pt.ua.hipereats.application.port.out.BookingRepository;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.PeakWindow;
import pt.ua.hipereats.domain.maintenance.SlaRule;
import pt.ua.hipereats.domain.maintenance.TicketReason;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/** A scooter reports a fault in its telemetry (HE-197). The ports are in-memory fakes. */
class ReportFaultServiceTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final String BRAKE = "BRAKE_FAULT";
    private static final String MOTOR = "MOTOR_FAULT";

    private final InMemoryScooters scooters = new InMemoryScooters();
    private final InMemoryBookings bookings = new InMemoryBookings();
    private final List<MaintenanceTicket> tickets = new ArrayList<>();
    private Instant now = lisbon("2026-12-10T18:50");

    private static Instant lisbon(String time) {
        return LocalDateTime.parse(time).atZone(LISBON).toInstant();
    }

    private void report(String fault, Instant reportedAt) {
        new ReportFaultService(
                        scooters,
                        bookings,
                        new MaintenanceTicketRepository() {
                            @Override
                            public MaintenanceTicket save(MaintenanceTicket ticket) {
                                MaintenanceTicket saved = ticket.withId(tickets.size() + 1L);
                                tickets.add(saved);
                                return saved;
                            }

                            @Override
                            public Optional<MaintenanceTicket> findById(long id) {
                                return tickets.stream()
                                        .filter(t -> t.id() == id)
                                        .findFirst();
                            }

                            @Override
                            public Optional<MaintenanceTicket> findAndLock(long id) {
                                return findById(id);
                            }

                            @Override
                            public List<MaintenanceTicket> findAll() {
                                return List.copyOf(tickets);
                            }
                        },
                        (code, faultCode) -> tickets.stream()
                                .anyMatch(ticket ->
                                        ticket.scooterCode().equals(code) && faultCode.equals(ticket.faultCode())),
                        new SlaRule(
                                List.of(PeakWindow.parse("11:30-14:30"), PeakWindow.parse("19:00-22:00")),
                                Duration.ofHours(2),
                                Duration.ofHours(8),
                                LISBON),
                        Clock.fixed(now, LISBON))
                .report("AV-01", fault, reportedAt);
    }

    private void report(String fault) {
        report(fault, now);
    }

    private void useStartedAt(Instant startedAt) {
        scooters.put("AV-01", ScooterState.IN_USE);
        bookings.save(new Booking(
                7L, 3L, "AV-01", BookingStatus.IN_USE, "Rua Direita 10", BigDecimal.ONE, 9L, null, startedAt));
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: an available scooter that reports a fault goes to maintenance")
    void whenAnAvailableScooterReportsAFault_thenItGoesToMaintenance() {
        scooters.put("AV-01", ScooterState.AVAILABLE);

        report(BRAKE);

        assertThat(scooters.stateOf("AV-01")).isEqualTo(ScooterState.MAINTENANCE);
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: an available scooter that reports a fault gets an open ticket with that fault")
    void whenAnAvailableScooterReportsAFault_thenAnOpenTicketWithTheFaultIsStored() {
        scooters.put("AV-01", ScooterState.AVAILABLE);

        report(BRAKE, now.minusSeconds(3));

        assertThat(tickets).singleElement().satisfies(ticket -> {
            assertThat(ticket.scooterCode()).isEqualTo("AV-01");
            assertThat(ticket.reason()).isEqualTo(TicketReason.FAULT);
            assertThat(ticket.faultCode()).isEqualTo(BRAKE);
            assertThat(ticket.status()).isEqualTo(TicketStatus.OPEN);
            assertThat(ticket.openedAt()).isEqualTo(now);
            assertThat(ticket.bookingId()).isNull();
        });
    }

    @ParameterizedTest
    @Requirement("HE-197")
    @DisplayName("BR9: the ticket of a reported fault is due by the SLA of the moment it is opened")
    @CsvSource({
        "2026-12-10T18:50, 2026-12-10T21:00",
        "2026-12-10T11:30, 2026-12-10T13:30",
        "2026-12-10T14:29, 2026-12-10T16:29"
    })
    void whenAFaultIsReportedAtThisTime_thenTheTicketIsDueByTheSla(String reportedAt, String dueAt) {
        scooters.put("AV-01", ScooterState.AVAILABLE);
        now = lisbon(reportedAt);

        report(BRAKE);

        assertThat(tickets).singleElement().extracting(MaintenanceTicket::dueAt).isEqualTo(lisbon(dueAt));
    }

    @Test
    @Requirement("HE-197")
    void whenAFaultIsReported_thenTheScooterIsLockedWhileItChanges() {
        scooters.put("AV-01", ScooterState.AVAILABLE);

        report(BRAKE);

        assertThat(scooters.locked).containsExactly("AV-01");
    }

    @ParameterizedTest
    @Requirement("HE-197")
    @DisplayName("BR8: a second reading with a fault does not open a second ticket")
    @CsvSource({BRAKE, MOTOR})
    void whenASecondReadingReportsAFault_thenThereIsStillOneTicket(String secondFault) {
        scooters.put("AV-01", ScooterState.AVAILABLE);
        report(BRAKE);

        report(secondFault);

        assertThat(tickets)
                .singleElement()
                .extracting(MaintenanceTicket::faultCode)
                .isEqualTo(BRAKE);
        assertThat(scooters.stateOf("AV-01")).isEqualTo(ScooterState.MAINTENANCE);
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: a scooter back in service with a fault whose ticket is unresolved gets no second ticket")
    void whenAnAvailableScooterRepeatsAFaultWithAnUnresolvedTicket_thenItGoesToMaintenanceWithTheSameTicket() {
        scooters.put("AV-01", ScooterState.AVAILABLE);
        report(BRAKE);
        scooters.put("AV-01", ScooterState.AVAILABLE);

        report(BRAKE);

        assertThat(tickets).hasSize(1);
        assertThat(scooters.stateOf("AV-01")).isEqualTo(ScooterState.MAINTENANCE);
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: a scooter back in service that reports another fault gets a ticket for it")
    void whenAnAvailableScooterReportsAnotherFault_thenItGetsATicketForIt() {
        scooters.put("AV-01", ScooterState.AVAILABLE);
        report(BRAKE);
        scooters.put("AV-01", ScooterState.AVAILABLE);

        report(MOTOR);

        assertThat(tickets).extracting(MaintenanceTicket::faultCode).containsExactly(BRAKE, MOTOR);
    }

    @ParameterizedTest
    @Requirement("HE-197")
    @DisplayName("BR8: a fault does not change a scooter that is neither available nor in use")
    @EnumSource(
            value = ScooterState.class,
            mode = Mode.EXCLUDE,
            names = {"AVAILABLE", "IN_USE"})
    void whenAScooterInAnotherStateReportsAFault_thenNothingChanges(ScooterState state) {
        scooters.put("AV-01", state);

        report(BRAKE);

        assertThat(scooters.stateOf("AV-01")).isEqualTo(state);
        assertThat(tickets).isEmpty();
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: a fault during a use is stored on the use, and handled when it ends")
    void whenAScooterInUseReportsAFault_thenTheFaultIsStoredOnTheUseAndNothingElseChanges() {
        useStartedAt(now.minusSeconds(600));

        report(BRAKE);

        assertThat(bookings.byId.get(7L).faultCode()).isEqualTo(BRAKE);
        assertThat(bookings.byId.get(7L).status()).isEqualTo(BookingStatus.IN_USE);
        assertThat(scooters.stateOf("AV-01")).isEqualTo(ScooterState.IN_USE);
        assertThat(tickets).isEmpty();
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: the latest of two faults during a use is the one stored on it")
    void whenAScooterInUseReportsAnotherFault_thenTheUseKeepsTheLatest() {
        useStartedAt(now.minusSeconds(600));
        report(BRAKE);

        report(MOTOR);

        assertThat(bookings.byId.get(7L).faultCode()).isEqualTo(MOTOR);
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: a fault reported before the use started is not this use's")
    void whenTheFaultWasReportedBeforeTheUseStarted_thenItIsNotStoredOnTheUse() {
        useStartedAt(now);

        report(BRAKE, now.minusMillis(1));

        assertThat(bookings.byId.get(7L).faultCode()).isNull();
    }

    @Test
    @Requirement("HE-197")
    @DisplayName("BR8: a fault reported at the moment the use started is this use's")
    void whenTheFaultIsReportedWhenTheUseStarts_thenItIsStoredOnTheUse() {
        useStartedAt(now);

        report(BRAKE, now);

        assertThat(bookings.byId.get(7L).faultCode()).isEqualTo(BRAKE);
    }

    @Test
    @Requirement("HE-197")
    void whenAScooterThatIsNotRegisteredReportsAFault_thenItIsIgnored() {
        assertThatCode(() -> report(BRAKE)).doesNotThrowAnyException();
        assertThat(tickets).isEmpty();
    }

    private static final class InMemoryBookings implements BookingRepository {
        private final Map<Long, Booking> byId = new HashMap<>();

        @Override
        public Optional<Booking> findActiveByCourier(long courierId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Booking> findById(long id) {
            return Optional.ofNullable(byId.get(id));
        }

        /** Part of the port on dev (HE-33). */
        public Optional<Booking> findByIdAgain(long id) {
            return findById(id);
        }

        @Override
        public List<Booking> findReservations() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Booking> findInUseByScooter(String scooterCode) {
            return byId.values().stream()
                    .filter(b -> b.status() == BookingStatus.IN_USE
                            && b.scooterCode().equals(scooterCode))
                    .findFirst();
        }

        @Override
        public Booking save(Booking booking) {
            byId.put(booking.id(), booking);
            return booking;
        }
    }

    /** The scooters by code; a change of state must start from the stored state. */
    private static final class InMemoryScooters implements ScooterRepository {
        private final Map<String, Scooter> byCode = new HashMap<>();
        private final List<String> locked = new ArrayList<>();

        void put(String code, ScooterState state) {
            add(new Scooter(code, ScooterType.STANDARD, state, 1L));
        }

        ScooterState stateOf(String code) {
            return byCode.get(code).state();
        }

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
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Scooter> findByStoreAndState(long storeId, ScooterState state) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Scooter> findAndLock(String code) {
            locked.add(code);
            return findByCode(code);
        }

        @Override
        public void update(Scooter scooter, ScooterState from) {
            assertThat(stateOf(scooter.code())).isEqualTo(from);
            byCode.put(scooter.code(), scooter);
        }
    }
}
