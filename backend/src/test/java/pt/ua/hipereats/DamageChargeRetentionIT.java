package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * The damage charge of a ticket stays with the ticket (HE-203, BR11): deleting the ticket is refused while
 * its charge exists, so that a financial record never disappears with the ticket. Through a real PostgreSQL.
 */
@IntegrationTest
class DamageChargeRetentionIT {

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private FleetTestData data;
    private long storeId;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        data = new FleetTestData(dataSource);
        storeId = data.createStore(10);
    }

    @Requirement("HE-203")
    @Test
    void whenTheTicketOfADamageChargeIsDeleted_thenTheDeletionIsRefusedAndTheChargeStays() {
        long ticket = resolvedTicketWithDamageCharge();

        assertThatThrownBy(() -> jdbc.update("DELETE FROM maintenance_tickets WHERE id = ?", ticket))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM charges WHERE maintenance_ticket_id = ?", Long.class, ticket))
                .isEqualTo(1L);
    }

    private long resolvedTicketWithDamageCharge() {
        String code = data.addScooter(storeId, ScooterState.MAINTENANCE);
        long ticket = jdbc.queryForObject(
                """
                INSERT INTO maintenance_tickets (scooter_code, reason, status, opened_at, due_at, resolved_at)
                VALUES (?, 'LOW_BATTERY', 'RESOLVED', now(), now() + INTERVAL '2 hours', now()) RETURNING id
                """,
                Long.class,
                code);
        jdbc.update(
                """
                INSERT INTO charges (booking_id, type, amount, status, created_at, maintenance_ticket_id)
                VALUES (NULL, 'DAMAGE', 600.00, 'PENDING', now(), ?)
                """,
                ticket);
        return ticket;
    }
}
