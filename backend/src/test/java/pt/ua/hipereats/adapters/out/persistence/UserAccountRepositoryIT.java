package pt.ua.hipereats.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.application.EmailAlreadyUsedException;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/** The accounts table on the real PostgreSQL, created by the Flyway migration. */
@IntegrationTest
class UserAccountRepositoryIT {

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private TransactionTemplate transaction;

    @BeforeEach
    void emptyTheTable() {
        // An assigned ticket refers to its technician (HE-202) and a damage charge keeps its ticket (RESTRICT,
        // HE-203): another IT may leave them, so the charges and the tickets of the technicians go first, as in
        // TestAccounts.deleteAll.
        jdbc.sql("DELETE FROM charges WHERE maintenance_ticket_id IN"
                        + " (SELECT id FROM maintenance_tickets WHERE technician_id IS NOT NULL)")
                .update();
        jdbc.sql("DELETE FROM maintenance_tickets WHERE technician_id IS NOT NULL")
                .update();
        jdbc.sql("DELETE FROM user_accounts").update();
    }

    @Test
    void whenAccountIsSaved_thenItIsFoundByEmailWithItsRole() {
        UserAccount saved = accounts.save(UserAccount.newAccount("rita@example.test", Role.COURIER));

        assertThat(saved.id()).isNotNull();
        assertThat(accounts.findByEmail("rita@example.test"))
                .get()
                .extracting(UserAccount::role)
                .isEqualTo(Role.COURIER);
    }

    /**
     * The unique constraint of the database refuses the second account; the adapter reports it as
     * the email already used (409), for two admins who create the same email at once (HE-35).
     */
    @Test
    @Requirement("HE-35")
    void whenEmailIsAlreadyUsed_thenTheDatabaseRefusesTheSecondAccount() {
        accounts.save(UserAccount.newAccount("rita@example.test", Role.COURIER));

        assertThatThrownBy(() -> accounts.save(UserAccount.newAccount("rita@example.test", Role.ADMIN)))
                .isInstanceOf(EmailAlreadyUsedException.class);
    }

    @Test
    @Requirement("HE-36")
    void whenAccountIsDeactivated_thenTheChangeIsStored() {
        UserAccount rita = accounts.save(UserAccount.newAccount("rita@example.test", Role.COURIER));

        Instant at = Instant.parse("2026-11-28T10:00:00.123456Z");

        accounts.save(rita.deactivate(at));

        assertThat(accounts.findById(rita.id())).get().satisfies(found -> {
            assertThat(found.active()).isFalse();
            assertThat(found.deactivatedAt()).isEqualTo(at);
        });
    }

    @Test
    @Requirement("HE-36")
    void whenActiveAdminsAreLocked_thenOnlyTheActiveAdminsAreReturnedInOrderOfId() {
        UserAccount sofia = accounts.save(UserAccount.newAccount("sofia@example.test", Role.ADMIN));
        UserAccount ana = accounts.save(UserAccount.newAccount("ana@example.test", Role.ADMIN));
        UserAccount rui = accounts.save(UserAccount.newAccount("rui@example.test", Role.ADMIN));
        accounts.save(rui.deactivate(Instant.now()));
        accounts.save(UserAccount.newAccount("rita@example.test", Role.COURIER));

        var locked = transaction.execute(status -> accounts.lockActiveAdmins());

        assertThat(locked).extracting(UserAccount::id).containsExactly(sofia.id(), ana.id());
    }

    @Test
    void whenEmailIsUnknown_thenNothingIsFound() {
        assertThat(accounts.findByEmail("nobody@example.test")).isEmpty();
    }
}
