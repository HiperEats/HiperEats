package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;
import pt.ua.hipereats.FakePaymentGateway;
import pt.ua.hipereats.application.port.in.ClosedTicket;
import pt.ua.hipereats.application.port.out.ChargeAtStore;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.ChargeStatus;
import pt.ua.hipereats.domain.charge.ChargeType;
import pt.ua.hipereats.domain.charge.DamageRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.TicketAlreadyResolvedException;
import pt.ua.hipereats.domain.maintenance.TicketClosingForbiddenException;
import pt.ua.hipereats.domain.maintenance.TicketDamage;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/**
 * Closing a ticket charges a damaged or missing scooter to the chain at its contract value, once per ticket
 * (HE-205, BR11). The ports are in memory and the payment gateway is the fake of the tests.
 */
class CloseTicketServiceTest {

    private static final Instant OPENED = Instant.parse("2026-12-13T10:00:00Z");
    private static final Instant DUE = Instant.parse("2026-12-13T12:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-13T11:00:00Z");
    private static final String OPERATOR = "operator@example.test";
    private static final String OTHER_TECHNICIAN = "rita@example.test";

    private final Map<Long, MaintenanceTicket> tickets = new HashMap<>();
    private final Map<String, Scooter> scooters = new HashMap<>();
    private final List<Charge> charges = new ArrayList<>();
    private final FakePaymentGateway payments = new FakePaymentGateway();

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a standard scooter damaged by negligence is charged to the chain at € 600, and paid")
    void whenAStandardScooterIsDamagedByNegligence_thenTheChainIsCharged600() {
        openTicketFor(ScooterType.STANDARD);

        service().close(1L, OPERATOR, TicketDamage.NEGLIGENCE);

        assertThat(charges).singleElement().satisfies(charge -> {
            assertThat(charge.type()).isEqualTo(ChargeType.DAMAGE);
            assertThat(charge.maintenanceTicketId()).isEqualTo(1L);
            assertThat(charge.bookingId()).isNull();
            assertThat(charge.amount()).isEqualByComparingTo("600.00");
            assertThat(charge.status()).isEqualTo(ChargeStatus.PAID);
        });
        assertThat(payments.requests())
                .singleElement()
                .satisfies(sent -> assertThat(sent.amount()).isEqualByComparingTo("600.00"));
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a missing long-range scooter is charged to the chain at € 900")
    void whenALongRangeScooterIsMissing_thenTheChainIsCharged900() {
        openTicketFor(ScooterType.LONG_RANGE);

        service().close(1L, OPERATOR, TicketDamage.MISSING);

        assertThat(charges)
                .singleElement()
                .satisfies(charge -> assertThat(charge.amount()).isEqualByComparingTo("900.00"));
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a missing scooter is inactive after the closing, until an operator reactivates or retires it")
    void whenTheScooterIsMissing_thenItIsInactiveAndNotAvailable() {
        openTicketFor(ScooterType.STANDARD);

        service().close(1L, OPERATOR, TicketDamage.MISSING);

        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.INACTIVE);
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a scooter damaged by negligence is fixed, so it is available again after the closing")
    void whenTheScooterIsDamagedByNegligence_thenItIsAvailableAgain() {
        openTicketFor(ScooterType.STANDARD);

        service().close(1L, OPERATOR, TicketDamage.NEGLIGENCE);

        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.AVAILABLE);
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a ticket closed without damage charges nothing")
    void whenTheTicketIsClosedWithoutDamage_thenNothingIsCharged() {
        openTicketFor(ScooterType.STANDARD);

        ClosedTicket closed = service().close(1L, OPERATOR, TicketDamage.NONE);

        assertThat(closed.ticket().status()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(closed.damageCharge()).isEmpty();
        assertThat(charges).isEmpty();
        assertThat(payments.requests()).isEmpty();
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: the same ticket never creates a second damage charge")
    void whenTheTicketIsClosedAgain_thenNoSecondChargeIsCreated() {
        openTicketFor(ScooterType.STANDARD);
        CloseTicketService service = service();
        service.close(1L, OPERATOR, TicketDamage.NEGLIGENCE);

        assertThatThrownBy(() -> service.close(1L, OPERATOR, TicketDamage.MISSING))
                .isInstanceOf(TicketAlreadyResolvedException.class);

        assertThat(charges).hasSize(1);
        assertThat(payments.requests()).hasSize(1);
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a payment refused by Stripe leaves the damage charge FAILED and the ticket closed")
    void whenStripeRefusesTheDamageCharge_thenItIsFailedAndTheTicketStaysClosed() {
        openTicketFor(ScooterType.STANDARD);
        payments.refuseCharges();

        ClosedTicket closed = service().close(1L, OPERATOR, TicketDamage.NEGLIGENCE);

        assertThat(closed.ticket().status()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(tickets.get(1L).status()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.AVAILABLE);
        assertThat(charges).singleElement().satisfies(charge -> {
            assertThat(charge.status()).isEqualTo(ChargeStatus.FAILED);
            assertThat(charge.stripeReference()).isNull();
        });
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: the closing reports the damage charge it created, with its amount and its paid status")
    void whenTheTicketIsClosedWithDamage_thenTheClosingReportsThePaidDamageCharge() {
        openTicketFor(ScooterType.STANDARD);

        ClosedTicket closed = service().close(1L, OPERATOR, TicketDamage.NEGLIGENCE);

        assertThat(closed.damageCharge()).hasValueSatisfying(charge -> {
            assertThat(charge.amount()).isEqualByComparingTo("600.00");
            assertThat(charge.status()).isEqualTo(ChargeStatus.PAID);
        });
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a payment refused by Stripe is reported in the closing as a FAILED damage charge")
    void whenStripeRefusesTheDamageCharge_thenTheClosingReportsTheFailedCharge() {
        openTicketFor(ScooterType.STANDARD);
        payments.refuseCharges();

        ClosedTicket closed = service().close(1L, OPERATOR, TicketDamage.NEGLIGENCE);

        assertThat(closed.damageCharge())
                .hasValueSatisfying(charge -> assertThat(charge.status()).isEqualTo(ChargeStatus.FAILED));
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: an operator who deactivated the scooter under maintenance can still close its ticket")
    void whenTheScooterWasDeactivatedBeforeTheClosing_thenTheClosingSucceedsAndItStaysInactive() {
        openTicketFor(ScooterType.STANDARD, ScooterState.INACTIVE);

        ClosedTicket closed = service().close(1L, OPERATOR, TicketDamage.NONE);

        assertThat(closed.ticket().status()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.INACTIVE);
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: a scooter the operator put back in service before the closing stays available after it")
    void whenTheScooterWasPutBackInServiceBeforeTheClosing_thenItStaysAvailable() {
        openTicketFor(ScooterType.STANDARD, ScooterState.AVAILABLE);

        service().close(1L, OPERATOR, TicketDamage.NEGLIGENCE);

        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.AVAILABLE);
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: an inactive scooter that is missing at the closing stays inactive, and the chain is charged")
    void whenAnInactiveScooterIsMissingAtTheClosing_thenItStaysInactiveAndTheChainIsCharged() {
        openTicketFor(ScooterType.STANDARD, ScooterState.INACTIVE);

        service().close(1L, OPERATOR, TicketDamage.MISSING);

        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.INACTIVE);
        assertThat(charges).hasSize(1);
    }

    @Test
    @Requirement("HE-205")
    @DisplayName("BR11: an available scooter that is missing at the closing becomes inactive")
    void whenAnAvailableScooterIsMissingAtTheClosing_thenItBecomesInactive() {
        openTicketFor(ScooterType.STANDARD, ScooterState.AVAILABLE);

        service().close(1L, OPERATOR, TicketDamage.MISSING);

        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.INACTIVE);
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR11: a technician who is not assigned to the ticket cannot close it, and nothing changes")
    void whenATechnicianWhoIsNotAssignedCloses_thenItIsForbiddenAndNothingChanges() {
        openTicketFor(ScooterType.STANDARD);
        tickets.put(1L, tickets.get(1L).assignTo(7L));

        assertThatThrownBy(() -> service().close(1L, OTHER_TECHNICIAN, TicketDamage.NEGLIGENCE))
                .isInstanceOf(TicketClosingForbiddenException.class);

        assertThat(tickets.get(1L).status()).isNotEqualTo(TicketStatus.RESOLVED);
        assertThat(scooters.get("AV-01").state()).isEqualTo(ScooterState.MAINTENANCE);
        assertThat(charges).isEmpty();
    }

    @Test
    @Requirement("HE-205")
    @DisplayName(
            "BR11: a payment that gets no answer from Stripe leaves the damage charge FAILED and the ticket closed")
    void whenStripeDoesNotAnswerTheDamageCharge_thenItIsFailedAndTheTicketStaysClosed() {
        openTicketFor(ScooterType.STANDARD);
        payments.doNotAnswer();

        ClosedTicket closed = service().close(1L, OPERATOR, TicketDamage.NEGLIGENCE);

        assertThat(closed.ticket().status()).isEqualTo(TicketStatus.RESOLVED);
        assertThat(closed.damageCharge()).hasValueSatisfying(charge -> {
            assertThat(charge.status()).isEqualTo(ChargeStatus.FAILED);
            assertThat(charge.stripeReference()).isNull();
        });
    }

    private void openTicketFor(ScooterType type) {
        openTicketFor(type, ScooterState.MAINTENANCE);
    }

    private void openTicketFor(ScooterType type, ScooterState state) {
        scooters.put("AV-01", new Scooter("AV-01", type, state, 1L));
        tickets.put(1L, MaintenanceTicket.lowBattery("AV-01", OPENED, DUE, 7L).withId(1L));
    }

    private CloseTicketService service() {
        return new CloseTicketService(
                new InMemoryTickets(),
                new InMemoryScooters(),
                new Accounts(),
                new InMemoryCharges(),
                payments,
                new DamageRule(new BigDecimal("600.00"), new BigDecimal("900.00")),
                TransactionOperations.withoutTransaction(),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private final class InMemoryTickets implements MaintenanceTicketRepository {
        @Override
        public MaintenanceTicket save(MaintenanceTicket ticket) {
            tickets.put(ticket.id(), ticket);
            return ticket;
        }

        @Override
        public Optional<MaintenanceTicket> findById(long id) {
            return Optional.ofNullable(tickets.get(id));
        }

        @Override
        public Optional<MaintenanceTicket> findAndLock(long id) {
            return findById(id);
        }
    }

    private final class InMemoryScooters implements ScooterRepository {
        @Override
        public void add(Scooter scooter) {
            scooters.put(scooter.code(), scooter);
        }

        @Override
        public Optional<Scooter> findByCode(String code) {
            return Optional.ofNullable(scooters.get(code));
        }

        @Override
        public List<Scooter> findByStore(long storeId) {
            return List.copyOf(scooters.values());
        }

        @Override
        public List<Scooter> findByStoreAndState(long storeId, ScooterState state) {
            return scooters.values().stream().filter(s -> s.state() == state).toList();
        }

        @Override
        public Optional<Scooter> findAndLock(String code) {
            return findByCode(code);
        }

        @Override
        public void update(Scooter scooter, ScooterState from) {
            scooters.put(scooter.code(), scooter);
        }
    }

    /** The accounts: an active operator, who may close any ticket, and a technician who is not assigned to the ticket. */
    private static final class Accounts implements UserAccountRepository {
        private final UserAccount operator = new UserAccount(9L, OPERATOR, "Olga", Role.OPERATOR, null, true, null);
        private final UserAccount otherTechnician =
                new UserAccount(8L, OTHER_TECHNICIAN, "Rita", Role.TECHNICIAN, null, true, null);

        @Override
        public Optional<UserAccount> findByEmail(String email) {
            if (OPERATOR.equals(email)) {
                return Optional.of(operator);
            }
            return OTHER_TECHNICIAN.equals(email) ? Optional.of(otherTechnician) : Optional.empty();
        }

        @Override
        public Optional<UserAccount> findById(long id) {
            if (id == 9L) {
                return Optional.of(operator);
            }
            return id == 8L ? Optional.of(otherTechnician) : Optional.empty();
        }

        @Override
        public UserAccount save(UserAccount account) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<UserAccount> lockActiveAdmins() {
            return List.of();
        }

        @Override
        public List<UserAccount> findAll() {
            return List.of(operator);
        }

        @Override
        public boolean anyAdmin() {
            return false;
        }
    }

    private final class InMemoryCharges implements ChargeRepository {
        @Override
        public Charge save(Charge charge) {
            Charge stored = charge.id() == null ? charge.withId(charges.size() + 1L) : charge;
            charges.removeIf(existing -> existing.id().equals(stored.id()));
            charges.add(stored);
            return stored;
        }

        @Override
        public List<ChargeAtStore> findAllNewestFirst() {
            return charges.stream()
                    .map(charge -> new ChargeAtStore(charge, "AV-01", "Aveiro"))
                    .toList();
        }

        @Override
        public List<Charge> findAllPending() {
            return charges.stream()
                    .filter(charge -> charge.status() == ChargeStatus.PENDING)
                    .toList();
        }
    }
}
