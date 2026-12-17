package pt.ua.hipereats.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.fleet.ScooterState;

/**
 * The charges to the chain on the real PostgreSQL, with the scooter and the store of their use or, for a damage
 * charge (HE-205, BR11), of their maintenance ticket (HE-206).
 */
@IntegrationTest
class JpaChargeRepositoryIT {

    private static final Instant STARTED = Instant.parse("2026-12-10T11:30:00Z");
    private static final Instant ENDED_EARLIER = Instant.parse("2026-12-10T12:00:00Z");
    private static final Instant ENDED_LATER = Instant.parse("2026-12-10T13:00:00Z");

    @Autowired
    private ChargeRepository charges;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private JdbcClient jdbc;

    private FleetTestData data;

    @BeforeEach
    void testData(@Autowired DataSource dataSource) {
        data = new FleetTestData(dataSource);
    }

    /** A use in progress of the scooter {@code code}, by a courier of its own (BR4). */
    private long useOf(String code) {
        long courier = accounts.save(
                        UserAccount.newAccount("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER))
                .id();
        data.addShift(courier, Instant.parse("2026-12-10T06:00:00Z"), Instant.parse("2026-12-10T23:00:00Z"));
        long shift = jdbc.sql("SELECT id FROM shifts WHERE courier_id = :courier")
                .param("courier", courier)
                .query(Long.class)
                .single();
        return jdbc.sql("INSERT INTO bookings (courier_id, scooter_code, status, delivery_address,"
                        + " delivery_distance_km, shift_id, started_at)"
                        + " VALUES (:courier, :code, 'IN_USE', 'Rua Direita 10, Aveiro', 1, :shift, :started)"
                        + " RETURNING id")
                .param("courier", courier)
                .param("code", code)
                .param("shift", shift)
                .param("started", Timestamp.from(STARTED))
                .query(Long.class)
                .single();
    }

    /** A maintenance ticket of the scooter {@code code}, as the one a damage charge is for (BR11). */
    private long ticketOf(String code) {
        return jdbc.sql("INSERT INTO maintenance_tickets (scooter_code, reason, status, opened_at, due_at)"
                        + " VALUES (:code, 'LOW_BATTERY', 'OPEN', now(), now() + INTERVAL '2 hours') RETURNING id")
                .param("code", code)
                .query(Long.class)
                .single();
    }

    @Test
    @Requirement("HE-206")
    void whenTheChargesAreListed_thenTheMostRecentIsFirst() {
        long store = data.createStore("Leiria-" + UUID.randomUUID(), 10);
        long earlier = useOf(data.addScooter(store, ScooterState.IN_USE));
        long later = useOf(data.addScooter(store, ScooterState.IN_USE));
        charges.save(Charge.overtime(earlier, new BigDecimal("2.00"), ENDED_EARLIER));
        charges.save(Charge.overtime(later, new BigDecimal("4.00"), ENDED_LATER));

        assertThat(charges.findAllNewestFirst())
                .filteredOn(row -> row.charge().bookingId() != null
                        && Set.of(earlier, later).contains(row.charge().bookingId()))
                .extracting(row -> row.charge().bookingId())
                .containsExactly(later, earlier);
    }

    @Test
    @Requirement("HE-206")
    void whenAChargeIsListed_thenItKeepsTheScooterAndTheStoreOfItsUse() {
        String store = "Coimbra-" + UUID.randomUUID();
        long storeId = data.createStore(store, 10);
        String code = data.addScooter(storeId, ScooterState.IN_USE);
        long use = useOf(code);
        charges.save(Charge.overtime(use, new BigDecimal("2.00"), ENDED_EARLIER));

        assertThat(charges.findAllNewestFirst())
                .filteredOn(row -> Long.valueOf(use).equals(row.charge().bookingId()))
                .extracting(row -> row.scooterCode(), row -> row.storeName())
                .containsExactly(tuple(code, store));
    }

    @Test
    @Requirement("HE-206")
    void whenADamageChargeIsListed_thenItKeepsTheScooterAndTheStoreOfItsTicket() {
        String store = "Viseu-" + UUID.randomUUID();
        long storeId = data.createStore(store, 10);
        String code = data.addScooter(storeId, ScooterState.MAINTENANCE);
        long ticket = ticketOf(code);
        charges.save(Charge.damage(ticket, new BigDecimal("600.00"), ENDED_EARLIER));

        assertThat(charges.findAllNewestFirst())
                .filteredOn(row -> Long.valueOf(ticket).equals(row.charge().maintenanceTicketId()))
                .extracting(row -> row.scooterCode(), row -> row.storeName())
                .containsExactly(tuple(code, store));
    }
}
