package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.CourierUse;
import pt.ua.hipereats.application.port.out.CourierUseRepository;
import pt.ua.hipereats.application.port.out.UseAtStore;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.booking.Booking;

/** The courier dashboard: the uses of the logged-in courier, as the query shows them (HE-39, BR7, BR10). */
class CourierUsesServiceTest {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
    private static final String RITA = "rita@example.test";
    private static final long RITA_ID = 1L;
    private static final String JOANA = "joana@example.test";
    private static final long JOANA_ID = 2L;
    private static final long SHIFT = 7L;
    private static final String ADDRESS = "Rua Direita 10, Aveiro";

    /** The uses of every courier, as the repository reads them; the query on PostgreSQL is in CourierDashboardIT. */
    private static final class InMemoryUses implements CourierUseRepository {
        private final List<UseAtStore> uses = new ArrayList<>();

        void add(Booking use, String storeName, BigDecimal distanceKm) {
            uses.add(new UseAtStore(use, storeName, distanceKm));
        }

        @Override
        public List<UseAtStore> findUsesOf(long courierId) {
            return uses.stream()
                    .filter(stored -> stored.use().courierId() == courierId)
                    .toList();
        }
    }

    /** The couriers' accounts; the query only finds the courier by email. */
    private static final class InMemoryAccounts implements UserAccountRepository {
        private final Map<String, UserAccount> accounts = new HashMap<>();

        void courier(long id, String email) {
            accounts.put(email, new UserAccount(id, email, "Courier", Role.COURIER, 1L, true, null));
        }

        @Override
        public Optional<UserAccount> findByEmail(String email) {
            return Optional.ofNullable(accounts.get(email));
        }

        @Override
        public Optional<UserAccount> findById(long id) {
            throw new UnsupportedOperationException("the query finds the courier by email");
        }

        @Override
        public UserAccount save(UserAccount account) {
            throw new UnsupportedOperationException("the query does not change accounts");
        }

        @Override
        public List<UserAccount> lockActiveAdmins() {
            throw new UnsupportedOperationException("the query does not read admins");
        }

        @Override
        public List<UserAccount> findAll() {
            throw new UnsupportedOperationException("the query finds the courier by email");
        }

        @Override
        public boolean anyAdmin() {
            throw new UnsupportedOperationException("the query does not read admins");
        }
    }

    private final InMemoryUses uses = new InMemoryUses();
    private final InMemoryAccounts accounts = new InMemoryAccounts();

    {
        accounts.courier(RITA_ID, RITA);
        accounts.courier(JOANA_ID, JOANA);
    }

    private static Instant lisbon(String time) {
        return LocalDate.parse("2026-12-03")
                .atTime(LocalTime.parse(time))
                .atZone(LISBON)
                .toInstant();
    }

    /** The service with the platform clock fixed at this time of the day, in Europe/Lisbon. */
    private CourierUsesService serviceAt(String time) {
        return new CourierUsesService(accounts, uses, Clock.fixed(lisbon(time), LISBON));
    }

    /** A use still in progress: the booking as the start of a use stores it (HE-32). */
    private static Booking inProgress(long id, long courierId, String scooterCode, String startedAt) {
        return Booking.startUse(courierId, scooterCode, ADDRESS, new BigDecimal("1.5"), SHIFT, lisbon(startedAt))
                .withId(id);
    }

    /** A use the courier ended: the booking as the end of a use stores it, with its overtime (HE-34, BR7). */
    private static Booking ended(
            long id, long courierId, String scooterCode, String startedAt, String endedAt, String overtimeCharge) {
        return inProgress(id, courierId, scooterCode, startedAt).end(lisbon(endedAt), new BigDecimal(overtimeCharge));
    }

    @Test
    @Requirement("HE-39")
    @DisplayName("BR7, BR10: a use of 40 min and 12.5 km that ended 16 min after its shift shows EUR 2 of overtime")
    void whenUseEndedAfterItsShift_thenItShowsDurationDistanceAndOvertimeCharge() {
        uses.add(ended(1L, RITA_ID, "AV-01", "10:00", "10:40", "2.00"), "Aveiro", new BigDecimal("12.5"));

        List<CourierUse> listed = serviceAt("18:00").usesOf(RITA);

        assertThat(listed).singleElement().satisfies(use -> {
            assertThat(use.state()).isEqualTo(CourierUse.State.ENDED);
            assertThat(use.durationMinutes()).isEqualTo(40);
            assertThat(use.distanceKm()).isEqualByComparingTo("12.5");
            assertThat(use.overtimeCharge()).isEqualByComparingTo("2.00");
            assertThat(use.storeName()).isEqualTo("Aveiro");
            assertThat(use.endedAt()).isEqualTo(lisbon("10:40"));
        });
    }

    @Test
    @Requirement("HE-39")
    @DisplayName("BR10: a distance of 12.45 km shows as 12.5 km, half up to one decimal")
    void whenDistanceIsHalfwayToTheNextDecimal_thenItRoundsUp() {
        uses.add(ended(1L, RITA_ID, "AV-01", "10:00", "10:40", "0.00"), "Aveiro", new BigDecimal("12.450"));

        List<CourierUse> listed = serviceAt("18:00").usesOf(RITA);

        assertThat(listed)
                .singleElement()
                .satisfies(use -> assertThat(use.distanceKm()).isEqualByComparingTo("12.5"));
    }

    @Test
    @Requirement("HE-39")
    @DisplayName("BR10: a distance of 12.449 km shows as 12.4 km, the decimal below half is not rounded up")
    void whenDistanceIsJustBelowHalfwayToTheNextDecimal_thenItRoundsDown() {
        uses.add(ended(1L, RITA_ID, "AV-01", "10:00", "10:40", "0.00"), "Aveiro", new BigDecimal("12.449"));

        List<CourierUse> listed = serviceAt("18:00").usesOf(RITA);

        assertThat(listed)
                .singleElement()
                .satisfies(use -> assertThat(use.distanceKm()).isEqualByComparingTo("12.4"));
    }

    @Test
    @Requirement("HE-39")
    void whenUseIsInProgress_thenItsDistanceAndOvertimeChargeAreNotShownYet() {
        uses.add(inProgress(2L, RITA_ID, "AV-02", "11:30"), "Aveiro", new BigDecimal("0.4"));

        List<CourierUse> listed = serviceAt("12:00").usesOf(RITA);

        assertThat(listed).singleElement().satisfies(use -> {
            assertThat(use.state()).isEqualTo(CourierUse.State.IN_PROGRESS);
            assertThat(use.endedAt()).isNull();
            assertThat(use.distanceKm()).isNull();
            assertThat(use.overtimeCharge()).isNull();
        });
    }

    @Test
    @Requirement("HE-39")
    void whenUseIsInProgress_thenItsDurationIsCountedUpToNow() {
        uses.add(inProgress(2L, RITA_ID, "AV-02", "11:30"), "Aveiro", BigDecimal.ZERO);

        List<CourierUse> listed = serviceAt("11:55").usesOf(RITA);

        assertThat(listed)
                .singleElement()
                .satisfies(use -> assertThat(use.durationMinutes()).isEqualTo(25));
    }

    @Test
    @Requirement("HE-39")
    void whenCourierHasUsesInProgressAndEnded_thenTheOneInProgressComesFirstThenTheNewestFirst() {
        uses.add(ended(1L, RITA_ID, "AV-01", "12:00", "12:40", "0.00"), "Aveiro", new BigDecimal("3"));
        uses.add(ended(2L, RITA_ID, "AV-02", "19:10", "19:35", "0.00"), "Aveiro", new BigDecimal("4"));
        uses.add(inProgress(3L, RITA_ID, "AV-03", "19:40"), "Aveiro", BigDecimal.ZERO);

        List<String> order = serviceAt("20:00").usesOf(RITA).stream()
                .map(CourierUse::scooterCode)
                .toList();

        assertThat(order).containsExactly("AV-03", "AV-02", "AV-01");
    }

    @Test
    @Requirement("HE-39")
    void whenAnotherCourierHasUses_thenTheyAreNotListed() {
        uses.add(ended(1L, RITA_ID, "AV-01", "12:00", "12:40", "0.00"), "Aveiro", new BigDecimal("3"));
        uses.add(inProgress(2L, JOANA_ID, "AV-04", "12:10"), "Aveiro", BigDecimal.ZERO);

        List<Long> listed =
                serviceAt("20:00").usesOf(RITA).stream().map(CourierUse::id).toList();

        assertThat(listed).containsExactly(1L);
    }
}
