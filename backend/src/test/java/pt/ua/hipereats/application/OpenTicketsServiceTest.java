package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.OpenTicket;
import pt.ua.hipereats.application.port.out.TicketAtStore;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.charge.DamageRule;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.SlaStatus;
import pt.ua.hipereats.domain.maintenance.SlaWarningRule;

/**
 * The open tickets by SLA deadline (HE-62), and which of them the caller can close (HE-203). The ports are
 * in-memory fakes.
 */
class OpenTicketsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T13:30:00Z");
    private static final String OPERATOR = "operator@example.test";
    private static final String TECHNICIAN = "technician@example.test";
    private static final String OTHER_TECHNICIAN = "other@example.test";

    private final List<TicketAtStore> stored = new ArrayList<>();
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final OpenTicketsService service = new OpenTicketsService(
            () -> List.copyOf(stored),
            new SlaWarningRule(Duration.ofMinutes(30)),
            Clock.fixed(NOW, ZoneOffset.UTC),
            accounts,
            new DamageRule(new BigDecimal("600.00"), new BigDecimal("900.00")));

    @BeforeEach
    void accountsExist() {
        given(accounts.findByEmail(OPERATOR))
                .willReturn(Optional.of(new UserAccount(1L, OPERATOR, Role.OPERATOR, true, null)));
        given(accounts.findByEmail(TECHNICIAN))
                .willReturn(Optional.of(new UserAccount(21L, TECHNICIAN, Role.TECHNICIAN, true, null)));
        given(accounts.findByEmail(OTHER_TECHNICIAN))
                .willReturn(Optional.of(new UserAccount(22L, OTHER_TECHNICIAN, Role.TECHNICIAN, true, null)));
    }

    private static MaintenanceTicket ticket(long id, String openedAt, String dueAt) {
        return MaintenanceTicket.lowBattery(
                        "AV-0" + id,
                        Instant.parse("2026-12-10T" + openedAt + "Z"),
                        Instant.parse("2026-12-10T" + dueAt + "Z"),
                        7L)
                .withId(id);
    }

    private void store(MaintenanceTicket ticket) {
        stored.add(new TicketAtStore(ticket, "Aveiro", null, ScooterType.STANDARD));
    }

    private List<Long> listedIds() {
        return service.openTickets(OPERATOR).stream()
                .map(open -> open.ticket().id())
                .toList();
    }

    @Test
    @Requirement("HE-62")
    @DisplayName("BR9: the ticket with the earliest deadline comes first, whenever it was opened")
    void whenThereAreSeveralTickets_thenTheEarliestDeadlineComesFirst() {
        store(ticket(1, "08:00:00", "16:00:00"));
        store(ticket(2, "12:00:00", "14:00:00"));
        store(ticket(3, "11:00:00", "13:00:00"));

        assertThat(listedIds()).containsExactly(3L, 2L, 1L);
    }

    @Test
    @Requirement("HE-62")
    @DisplayName("BR9: of two tickets with the same deadline, the one opened first comes first, then the lowest id")
    void whenTwoTicketsHaveTheSameDeadline_thenTheOneOpenedFirstComesFirst() {
        store(ticket(3, "11:30:00", "13:30:00"));
        store(ticket(2, "11:30:00", "13:30:00"));
        store(ticket(4, "11:29:00", "13:30:00"));

        assertThat(listedIds()).containsExactly(4L, 2L, 3L);
    }

    @Test
    @Requirement("HE-62")
    @DisplayName("BR16: each ticket has its mark at the time of the platform clock")
    void whenTheTicketsAreListed_thenEachIsMarkedByItsDeadline() {
        store(ticket(1, "11:00:00", "13:29:59"));
        store(ticket(2, "12:00:00", "14:00:00"));
        store(ticket(3, "12:00:01", "14:00:01"));

        assertThat(service.openTickets(OPERATOR))
                .extracting(OpenTicket::slaStatus)
                .containsExactly(SlaStatus.BREACHED, SlaStatus.AT_RISK, SlaStatus.ON_TIME);
    }

    @Test
    @Requirement("HE-62")
    void whenATicketIsListed_thenItHasItsStoreAndItsTechnician() {
        MaintenanceTicket assigned = ticket(1, "12:00:00", "14:00:00").assignTo(42L);
        stored.add(new TicketAtStore(assigned, "Aveiro", "Tiago", ScooterType.STANDARD));

        assertThat(service.openTickets(OPERATOR))
                .containsExactly(
                        new OpenTicket(assigned, "Aveiro", "Tiago", SlaStatus.AT_RISK, true, new BigDecimal("600.00")));
    }

    @Test
    @Requirement("HE-62")
    void whenThereAreNoOpenTickets_thenTheListIsEmpty() {
        assertThat(service.openTickets(OPERATOR)).isEmpty();
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR11: an operator can close any open ticket, so every ticket of the list is closable for them")
    void whenTheCallerIsAnOperator_thenEveryTicketIsClosable() {
        store(ticket(1, "12:00:00", "14:00:00"));
        store(ticket(2, "12:00:00", "15:00:00").assignTo(22L));

        assertThat(service.openTickets(OPERATOR))
                .extracting(OpenTicket::closable)
                .containsOnly(true);
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR11: a technician can close the tickets with no technician and their own, not another technician's")
    void whenTheCallerIsATechnician_thenOnlyTheUnassignedAndTheirOwnAreClosable() {
        store(ticket(1, "12:00:00", "14:00:00"));
        store(ticket(2, "12:00:00", "15:00:00").assignTo(21L));
        store(ticket(3, "12:00:00", "16:00:00").assignTo(22L));

        assertThat(service.openTickets(TECHNICIAN))
                .extracting(open -> open.ticket().id(), OpenTicket::closable)
                .containsExactly(tuple(1L, true), tuple(2L, true), tuple(3L, false));
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR11: a caller whose account is not known cannot close any ticket")
    void whenTheCallerHasNoAccount_thenNoTicketIsClosable() {
        store(ticket(1, "12:00:00", "14:00:00"));

        assertThat(service.openTickets("nobody@example.test"))
                .extracting(OpenTicket::closable)
                .containsOnly(false);
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR11: an open ticket says what a damage would charge the chain: 600 euros, or 900 for long range")
    void whenTheTicketsAreListed_thenEachSaysItsDamageCharge() {
        stored.add(new TicketAtStore(ticket(1, "12:00:00", "14:00:00"), "Aveiro", null, ScooterType.STANDARD));
        stored.add(new TicketAtStore(ticket(2, "12:00:00", "15:00:00"), "Aveiro", null, ScooterType.LONG_RANGE));

        assertThat(service.openTickets(OPERATOR))
                .extracting(OpenTicket::chargeIfDamaged)
                .containsExactly(new BigDecimal("600.00"), new BigDecimal("900.00"));
    }
}
