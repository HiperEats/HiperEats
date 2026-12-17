package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.in.AvailableScooter;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.TelemetryRepository;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.RangeRule;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.fleet.ScooterTypeRule;
import pt.ua.hipereats.domain.telemetry.TelemetryReading;

class ScooterDiscoveryServiceTest {

    private static final long AVEIRO = 1L;
    private static final long ILHAVO = 2L;
    private static final BigDecimal ONE_KM = BigDecimal.ONE;
    /** A courier of the Aveiro store: the store comes from the courier's account (HE-35). */
    private static final String RITA = "rita@example.test";
    /** A courier of the Ílhavo store. */
    private static final String JOANA = "joana@example.test";
    /** A courier account of before HE-35, without a store. */
    private static final String NO_STORE = "nostore@example.test";

    /** Scooters kept in memory; the query on PostgreSQL is covered by the HE-31 scenarios. */
    /** HE-215: the courier lists the scooters for a delivery order of their store, with its distance. */
    @Nested
    @Requirement("HE-215")
    class ForADeliveryOrder {

        @Test
        void whenTheCourierListsForAnOrder_thenTheOrdersDistanceIsUsed() {
            scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
            scooter("AV-08", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 80);
            long order = orders.add(AVEIRO, "Rua de Aveiro 5", "2.50");

            // BR14: a standard scooter serves up to 2 km, so only the long-range one is listed.
            assertThat(service.availableForOrder(RITA, order))
                    .extracting(AvailableScooter::code)
                    .containsExactly("AV-08");
        }

        @Test
        void whenTheOrderDoesNotExist_thenNotFound() {
            assertThatThrownBy(() -> service.availableForOrder(RITA, 999L)).isInstanceOf(OrderNotFoundException.class);
        }

        @Test
        void whenTheOrderIsOfAnotherStore_thenRefused() {
            long order = orders.add(ILHAVO, "Rua de Ilhavo 5", "1");

            assertThatThrownBy(() -> service.availableForOrder(RITA, order))
                    .isInstanceOf(OrderOfAnotherStoreException.class);
        }
    }

    private static final class InMemoryScooters implements ScooterRepository {
        private final List<Scooter> scooters = new ArrayList<>();

        @Override
        public void add(Scooter scooter) {
            scooters.add(scooter);
        }

        @Override
        public Optional<Scooter> findByCode(String code) {
            return scooters.stream().filter(s -> s.code().equals(code)).findFirst();
        }

        @Override
        public List<Scooter> findByStore(long storeId) {
            return scooters.stream().filter(s -> s.storeId() == storeId).toList();
        }

        @Override
        public List<Scooter> findByStoreAndState(long storeId, ScooterState state) {
            return scooters.stream()
                    .filter(s -> s.storeId() == storeId && s.state() == state)
                    .toList();
        }

        /** Discovery only reads scooters; changing their state is not part of it. */
        @Override
        public Optional<Scooter> findAndLock(String code) {
            throw new UnsupportedOperationException("discovery does not lock scooters");
        }

        @Override
        public void update(Scooter scooter, ScooterState from) {
            throw new UnsupportedOperationException("discovery does not change scooters");
        }
    }

    private static final class InMemoryTelemetry implements TelemetryRepository {
        private final Map<String, TelemetryReading> latest = new HashMap<>();

        @Override
        public Optional<TelemetryReading> findLatest(String scooterCode) {
            return Optional.ofNullable(latest.get(scooterCode));
        }

        @Override
        public void saveLatest(TelemetryReading reading) {
            latest.put(reading.scooterCode(), reading);
        }
    }

    /** The accounts of the couriers; discovery only reads the courier's store. */
    private static final class InMemoryAccounts implements UserAccountRepository {
        private final Map<String, UserAccount> accounts = new HashMap<>();

        void courier(String email, Long storeId) {
            accounts.put(
                    email,
                    new UserAccount((long) accounts.size() + 1, email, "Courier", Role.COURIER, storeId, true, null));
        }

        @Override
        public Optional<UserAccount> findByEmail(String email) {
            return Optional.ofNullable(accounts.get(email));
        }

        @Override
        public Optional<UserAccount> findById(long id) {
            throw new UnsupportedOperationException("discovery finds the courier by email");
        }

        @Override
        public UserAccount save(UserAccount account) {
            throw new UnsupportedOperationException("discovery does not change accounts");
        }

        @Override
        public List<UserAccount> lockActiveAdmins() {
            throw new UnsupportedOperationException("discovery does not read admins");
        }

        @Override
        public List<UserAccount> findAll() {
            throw new UnsupportedOperationException("discovery finds the courier by email");
        }

        @Override
        public boolean anyAdmin() {
            throw new UnsupportedOperationException("discovery does not read admins");
        }
    }

    private final InMemoryScooters scooters = new InMemoryScooters();
    private final InMemoryTelemetry telemetry = new InMemoryTelemetry();
    private final InMemoryAccounts accounts = new InMemoryAccounts();
    private final InMemoryDeliveryOrders orders = new InMemoryDeliveryOrders();
    private final ScooterDiscoveryService service = new ScooterDiscoveryService(
            scooters,
            telemetry,
            accounts,
            orders,
            new RangeRule(new BigDecimal("25"), new BigDecimal("50"), new BigDecimal("1.2")),
            new ScooterTypeRule(new BigDecimal("2")));

    {
        accounts.courier(RITA, AVEIRO);
        accounts.courier(JOANA, ILHAVO);
        accounts.courier(NO_STORE, null);
    }

    private void scooter(String code, ScooterType type, ScooterState state, long storeId, int batteryPercent) {
        scooters.add(new Scooter(code, type, state, storeId));
        telemetry.saveLatest(new TelemetryReading(
                code, OffsetDateTime.parse("2026-11-27T19:40:00.000Z"), batteryPercent, 40.6405, -8.6538, true, null));
    }

    private List<String> codesAvailableTo(String courier, BigDecimal deliveryDistanceKm) {
        return service.availableFor(courier, deliveryDistanceKm).stream()
                .map(AvailableScooter::code)
                .toList();
    }

    /** What Rita, a courier of the Aveiro store, sees. */
    private List<String> codesAvailableAtAveiro(BigDecimal deliveryDistanceKm) {
        return codesAvailableTo(RITA, deliveryDistanceKm);
    }

    @Test
    @Requirement("HE-31")
    void whenScooterBelongsToAnotherStore_thenItIsNotListed() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        scooter("IL-01", ScooterType.STANDARD, ScooterState.AVAILABLE, ILHAVO, 80);

        assertThat(codesAvailableAtAveiro(ONE_KM)).containsExactly("AV-01");
    }

    @Test
    @Requirement("HE-31")
    void whenCourierWorksAtAnotherStore_thenTheScootersOfThatStoreAreListed() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        scooter("IL-01", ScooterType.STANDARD, ScooterState.AVAILABLE, ILHAVO, 80);

        assertThat(codesAvailableTo(JOANA, ONE_KM)).containsExactly("IL-01");
    }

    /**
     * Since HE-35 every courier account has a store; only accounts created before it have none. Such a
     * courier has no "own store", so nothing is listed. No rule of the specification asks for an
     * error here, so none is invented.
     */
    @Test
    @Requirement("HE-31")
    void whenCourierAccountHasNoStore_thenNoScooterIsListed() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

        assertThat(codesAvailableTo(NO_STORE, ONE_KM)).isEmpty();
    }

    /**
     * Not reached through the API, where a token without an account is refused before
     * ({@code ActiveAccountTokenValidator}); the query itself must still not fail or leak scooters.
     */
    @Test
    @Requirement("HE-31")
    void whenEmailHasNoAccount_thenNoScooterIsListed() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

        assertThat(codesAvailableTo("unknown@example.test", ONE_KM)).isEmpty();
    }

    @Test
    @Requirement("HE-31")
    @DisplayName("BR14: a standard scooter is listed for a delivery at 2.00 km")
    void whenDeliveryIsAt2KmAndScooterIsStandard_thenItIsListed() {
        scooter("AV-ST", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);

        assertThat(codesAvailableAtAveiro(new BigDecimal("2.00"))).containsExactly("AV-ST");
    }

    @Test
    @Requirement("HE-31")
    @DisplayName("BR14: at 2.01 km only the long-range scooter is listed, although the standard one has enough range")
    void whenDeliveryIsAt2Point01Km_thenOnlyTheLongRangeScooterIsListed() {
        scooter("AV-ST", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        scooter("AV-LR", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 80);

        assertThat(codesAvailableAtAveiro(new BigDecimal("2.01"))).containsExactly("AV-LR");
    }

    @Test
    @Requirement("HE-31")
    void whenScooterIsNotAvailable_thenItIsNotListed() {
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        scooter("AV-02", ScooterType.STANDARD, ScooterState.RESERVED, AVEIRO, 80);
        scooter("AV-03", ScooterType.STANDARD, ScooterState.MAINTENANCE, AVEIRO, 80);

        assertThat(codesAvailableAtAveiro(ONE_KM)).containsExactly("AV-01");
    }

    @Test
    @Requirement("HE-31")
    @DisplayName("BR1: an available scooter without enough range for the delivery is not listed")
    void whenRangeDoesNotCoverTheDelivery_thenScooterIsNotListed() {
        scooter("AV-LR1", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 15);
        scooter("AV-LR2", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 14);

        assertThat(codesAvailableAtAveiro(new BigDecimal("3"))).containsExactly("AV-LR1");
    }

    @Test
    @Requirement("HE-31")
    @DisplayName("BR1: a scooter that has not reported its battery yet is not listed")
    void whenScooterHasNoTelemetry_thenItIsNotListed() {
        scooters.add(new Scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO));

        assertThat(codesAvailableAtAveiro(ONE_KM)).isEmpty();
    }

    @Test
    @Requirement("HE-31")
    void whenScooterIsListed_thenItShowsItsTypeAndBattery() {
        scooter("AV-LR", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 60);

        assertThat(service.availableFor(RITA, ONE_KM))
                .containsExactly(new AvailableScooter("AV-LR", ScooterType.LONG_RANGE, 60));
    }

    @Test
    @Requirement("HE-31")
    void whenSeveralScootersAreListed_thenTheyAreOrderedByCode() {
        scooter("AV-03", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, AVEIRO, 80);
        scooter("AV-02", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, AVEIRO, 80);

        assertThat(codesAvailableAtAveiro(ONE_KM)).containsExactly("AV-01", "AV-02", "AV-03");
    }
}
