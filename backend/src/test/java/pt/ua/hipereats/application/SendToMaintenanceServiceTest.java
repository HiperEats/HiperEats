package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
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
import org.springframework.dao.OptimisticLockingFailureException;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterStateChangeRefusedException;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.PeakWindow;
import pt.ua.hipereats.domain.maintenance.SlaRule;
import pt.ua.hipereats.domain.maintenance.TicketReason;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/** An operator sends an available scooter to maintenance (HE-200). The ports are in-memory fakes. */
class SendToMaintenanceServiceTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final String REASON = "Brake lever is loose";

    private final InMemoryScooters scooters = new InMemoryScooters();
    private final List<MaintenanceTicket> tickets = new ArrayList<>();
    private Instant now = lisbon("2026-12-10T11:29");

    private static Instant lisbon(String time) {
        return LocalDateTime.parse(time).atZone(LISBON).toInstant();
    }

    private MaintenanceTicket send(String code) {
        SendToMaintenanceService service = new SendToMaintenanceService(
                scooters,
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

                    @Override
                    public List<MaintenanceTicket> findAll() {
                        return List.copyOf(tickets);
                    }
                },
                new SlaRule(
                        List.of(PeakWindow.parse("11:30-14:30"), PeakWindow.parse("19:00-22:00")),
                        Duration.ofHours(2),
                        Duration.ofHours(8),
                        LISBON),
                Clock.fixed(now, LISBON));
        return service.send(code, REASON);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR8: an available scooter sent to maintenance is stored in maintenance")
    void whenAvailableScooterIsSent_thenItIsStoredInMaintenance() {
        scooters.put("AV-01", ScooterState.AVAILABLE);

        send("AV-01");

        assertThat(scooters.stateOf("AV-01")).isEqualTo(ScooterState.MAINTENANCE);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR8: an available scooter sent to maintenance gets an open ticket with the operator's reason")
    void whenAvailableScooterIsSent_thenAnOpenTicketWithTheReasonIsStored() {
        scooters.put("AV-01", ScooterState.AVAILABLE);

        send("AV-01");

        assertThat(tickets).singleElement().satisfies(ticket -> {
            assertThat(ticket.scooterCode()).isEqualTo("AV-01");
            assertThat(ticket.reason()).isEqualTo(TicketReason.OPERATOR_REPORT);
            assertThat(ticket.description()).isEqualTo(REASON);
            assertThat(ticket.status()).isEqualTo(TicketStatus.OPEN);
            assertThat(ticket.openedAt()).isEqualTo(now);
            assertThat(ticket.bookingId()).isNull();
        });
    }

    @Test
    @Requirement("HE-200")
    void whenAvailableScooterIsSent_thenTheStoredTicketIsReturned() {
        scooters.put("AV-01", ScooterState.AVAILABLE);

        MaintenanceTicket sent = send("AV-01");

        assertThat(tickets).containsExactly(sent);
    }

    @ParameterizedTest
    @Requirement("HE-200")
    @DisplayName("BR9: the ticket is due by the SLA of the moment the scooter is sent")
    @CsvSource({
        "2026-12-10T11:29, 2026-12-10T13:30",
        "2026-12-10T14:29, 2026-12-10T16:29",
        "2026-12-10T22:00, 2026-12-11T06:00"
    })
    void whenScooterIsSentAtThisTime_thenTheTicketIsDueByTheSla(String sentAt, String dueAt) {
        scooters.put("AV-01", ScooterState.AVAILABLE);
        now = lisbon(sentAt);

        send("AV-01");

        assertThat(tickets).singleElement().extracting(MaintenanceTicket::dueAt).isEqualTo(lisbon(dueAt));
    }

    @Test
    @Requirement("HE-200")
    void whenScooterIsSent_thenItIsLockedWhileItChanges() {
        scooters.put("AV-01", ScooterState.AVAILABLE);

        send("AV-01");

        assertThat(scooters.locked).containsExactly("AV-01");
    }

    @ParameterizedTest
    @Requirement("HE-200")
    @DisplayName("BR8: sending a scooter that is not available is refused and stores nothing")
    @EnumSource(value = ScooterState.class, mode = Mode.EXCLUDE, names = "AVAILABLE")
    void whenScooterIsNotAvailable_thenItIsRefusedAndNothingIsStored(ScooterState state) {
        scooters.put("AV-01", state);

        assertThatThrownBy(() -> send("AV-01")).isInstanceOf(ScooterStateChangeRefusedException.class);
        assertThat(scooters.stateOf("AV-01")).isEqualTo(state);
        assertThat(tickets).isEmpty();
    }

    @Test
    @Requirement("HE-200")
    void whenScooterDoesNotExist_thenItIsNotFoundAndNoTicketIsStored() {
        assertThatThrownBy(() -> send("XX-99")).isInstanceOf(ScooterNotFoundException.class);
        assertThat(tickets).isEmpty();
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
            return byCode.values().stream().filter(s -> s.storeId() == storeId).toList();
        }

        @Override
        public List<Scooter> findByStoreAndState(long storeId, ScooterState state) {
            return findByStore(storeId).stream().filter(s -> s.state() == state).toList();
        }

        @Override
        public Optional<Scooter> findAndLock(String code) {
            locked.add(code);
            return findByCode(code);
        }

        @Override
        public void update(Scooter scooter, ScooterState from) {
            if (stateOf(scooter.code()) != from) {
                throw new OptimisticLockingFailureException("state of " + scooter.code() + " changed");
            }
            byCode.put(scooter.code(), scooter);
        }
    }
}
