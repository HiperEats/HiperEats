package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicketNotFoundException;
import pt.ua.hipereats.domain.maintenance.TicketAlreadyResolvedException;
import pt.ua.hipereats.domain.maintenance.TicketReason;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

class AssignTicketServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final Instant DUE = Instant.parse("2026-12-10T13:30:00Z");

    private final List<MaintenanceTicket> tickets = new ArrayList<>();
    private final List<UserAccount> accounts = new ArrayList<>();
    private AssignTicketService service;

    @BeforeEach
    void setUp() {
        service = new AssignTicketService(new InMemoryTickets(), new InMemoryAccounts());
    }

    private void openTicket() {
        tickets.add(MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L).withId(1L));
    }

    private void account(long id, Role role, boolean active) {
        accounts.add(new UserAccount(id, "account-" + id + "@example.test", "Name " + id, role, 1L, active, null));
    }

    @Test
    @Requirement("HE-202")
    void whenAnOpenTicketIsAssignedToAnActiveTechnician_thenItIsAssignedToThem() {
        openTicket();
        account(2L, Role.TECHNICIAN, true);

        MaintenanceTicket assigned = service.assign(1L, 2L);

        assertThat(assigned.status()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(assigned.technicianId()).isEqualTo(2L);
        assertThat(tickets).singleElement().satisfies(stored -> {
            assertThat(stored.status()).isEqualTo(TicketStatus.ASSIGNED);
            assertThat(stored.technicianId()).isEqualTo(2L);
        });
    }

    @Test
    @Requirement("HE-202")
    void whenTheTicketDoesNotExist_thenItIsNotFound() {
        account(2L, Role.TECHNICIAN, true);

        assertThatThrownBy(() -> service.assign(99L, 2L)).isInstanceOf(MaintenanceTicketNotFoundException.class);
    }

    @Test
    @Requirement("HE-202")
    void whenTheAccountIsNotATechnician_thenItIsRefusedAndTheTicketStaysOpen() {
        openTicket();
        account(2L, Role.OPERATOR, true);

        assertThatThrownBy(() -> service.assign(1L, 2L)).isInstanceOf(NotAnActiveTechnicianException.class);

        assertThat(tickets).singleElement().satisfies(stored -> {
            assertThat(stored.status()).isEqualTo(TicketStatus.OPEN);
        });
    }

    @Test
    @Requirement("HE-202")
    void whenTheTechnicianIsDeactivated_thenItIsRefusedAndTheTicketStaysOpen() {
        openTicket();
        account(2L, Role.TECHNICIAN, false);

        assertThatThrownBy(() -> service.assign(1L, 2L)).isInstanceOf(NotAnActiveTechnicianException.class);

        assertThat(tickets).singleElement().satisfies(stored -> {
            assertThat(stored.status()).isEqualTo(TicketStatus.OPEN);
        });
    }

    @Test
    @Requirement("HE-202")
    void whenThereIsNoSuchTechnicianAccount_thenItIsRefused() {
        openTicket();

        assertThatThrownBy(() -> service.assign(1L, 2L)).isInstanceOf(NotAnActiveTechnicianException.class);
    }

    @Test
    @Requirement("HE-202")
    void whenTheTicketIsResolved_thenItIsRefusedAndStaysResolved() {
        tickets.add(new MaintenanceTicket(
                1L, "AV-01", TicketReason.LOW_BATTERY, null, null, TicketStatus.RESOLVED, NOW, DUE, 7L, null));
        account(2L, Role.TECHNICIAN, true);

        assertThatThrownBy(() -> service.assign(1L, 2L)).isInstanceOf(TicketAlreadyResolvedException.class);

        assertThat(tickets).singleElement().satisfies(stored -> {
            assertThat(stored.status()).isEqualTo(TicketStatus.RESOLVED);
        });
    }

    /** Fake of the ticket port, in memory. */
    private class InMemoryTickets implements MaintenanceTicketRepository {

        @Override
        public MaintenanceTicket save(MaintenanceTicket ticket) {
            tickets.removeIf(stored -> stored.id().equals(ticket.id()));
            tickets.add(ticket);
            return ticket;
        }

        @Override
        public Optional<MaintenanceTicket> findById(long id) {
            return tickets.stream().filter(stored -> stored.id() == id).findFirst();
        }

        @Override
        public Optional<MaintenanceTicket> findAndLock(long id) {
            return findById(id);
        }

        @Override
        public List<MaintenanceTicket> findAll() {
            return tickets.stream().toList();
        }
    }

    /** Fake of the account port, in memory: only the lookup by id is used by the tickets. */
    private class InMemoryAccounts implements UserAccountRepository {

        @Override
        public Optional<UserAccount> findById(long id) {
            return accounts.stream().filter(account -> account.id() == id).findFirst();
        }

        @Override
        public Optional<UserAccount> findByEmail(String email) {
            throw new UnsupportedOperationException("not used by the tickets");
        }

        @Override
        public UserAccount save(UserAccount account) {
            throw new UnsupportedOperationException("not used by the tickets");
        }

        @Override
        public List<UserAccount> lockActiveAdmins() {
            throw new UnsupportedOperationException("not used by the tickets");
        }

        @Override
        public List<UserAccount> findAll() {
            throw new UnsupportedOperationException("not used by the tickets");
        }

        @Override
        public boolean anyAdmin() {
            throw new UnsupportedOperationException("not used by the tickets");
        }
    }
}
