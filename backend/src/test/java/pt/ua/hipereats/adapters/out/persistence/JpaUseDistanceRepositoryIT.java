package pt.ua.hipereats.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.application.port.out.UseDistanceRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.ScooterState;

/** The distance of each use on the real PostgreSQL, created by the Flyway migration (HE-198, BR10). */
@IntegrationTest
class JpaUseDistanceRepositoryIT {

    private static final Instant STARTED = Instant.parse("2026-12-10T11:30:00Z");

    @Autowired
    private UseDistanceRepository distances;

    @Autowired
    private UserAccountRepository accounts;

    @Autowired
    private JdbcClient jdbc;

    private FleetTestData data;
    private long store;

    @BeforeEach
    void aStore(@Autowired DataSource dataSource) {
        data = new FleetTestData(dataSource);
        store = data.createStore(10);
    }

    /** A use in progress by a courier of its own, since a courier has one active booking at a time (BR4). */
    private long useOfANewCourier() {
        long courier = accounts.save(
                        UserAccount.newAccount("courier-" + UUID.randomUUID() + "@example.test", Role.COURIER))
                .id();
        data.addShift(courier, Instant.parse("2026-12-10T06:00:00Z"), Instant.parse("2026-12-10T23:00:00Z"));
        long shift = jdbc.sql("SELECT id FROM shifts WHERE courier_id = :courier")
                .param("courier", courier)
                .query(Long.class)
                .single();
        String code = data.addScooter(store, ScooterState.IN_USE);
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

    @Test
    @Requirement("HE-198")
    void whenNoDistanceWasAddedToTheUse_thenItCoversZeroKilometres() {
        long use = useOfANewCourier();

        assertThat(distances.distanceOf(use)).isEqualByComparingTo(new BigDecimal("0"));
    }

    @Test
    @Requirement("HE-198")
    void whenDistancesAreAddedToTheUse_thenTheirSumIsKept() {
        long use = useOfANewCourier();

        distances.add(use, new BigDecimal("0.222"));
        distances.add(use, new BigDecimal("0.111"));

        assertThat(distances.distanceOf(use)).isEqualByComparingTo(new BigDecimal("0.333"));
    }

    @Test
    @Requirement("HE-198")
    void whenDistancesAreAddedToOneUse_thenAnotherUseCoversNothing() {
        long travelled = useOfANewCourier();
        long idle = useOfANewCourier();

        distances.add(travelled, new BigDecimal("0.500"));

        assertThat(distances.distanceOf(idle)).isEqualByComparingTo(new BigDecimal("0"));
    }
}
