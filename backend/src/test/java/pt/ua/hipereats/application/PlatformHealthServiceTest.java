package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.out.PlatformComponents;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/** The platform health page (HE-486): each component up or down, and the accounts of each role. */
class PlatformHealthServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    /** Fake of the components port: each check answers what the test sets. */
    private static class FakeComponents implements PlatformComponents {
        boolean databaseUp = true;
        boolean brokerSubscribed = true;
        Optional<Instant> lastTelemetryAt = Optional.of(NOW);

        @Override
        public boolean databaseUp() {
            return databaseUp;
        }

        @Override
        public boolean brokerSubscribed() {
            return brokerSubscribed;
        }

        @Override
        public Optional<Instant> lastTelemetryAt() {
            return lastTelemetryAt;
        }
    }

    private static PlatformHealthService service(FakeComponents components, List<UserAccount> accounts) {
        return new PlatformHealthService(components, () -> accounts, CLOCK);
    }

    private static UserAccount account(long id, Role role) {
        return new UserAccount(
                id, "user" + id + "@example.test", "User " + id, role, role.belongsToStore() ? 1L : null, true, null);
    }

    private static boolean up(PlatformHealth health, String component) {
        return health.components().stream()
                .filter(status -> status.name().equals(component))
                .findFirst()
                .orElseThrow()
                .up();
    }

    @Test
    @Requirement("HE-486")
    void every_component_is_up_when_every_check_passes() {
        PlatformHealth health = service(new FakeComponents(), List.of()).check();

        assertThat(up(health, "backend")).isTrue();
        assertThat(up(health, "database")).isTrue();
        assertThat(up(health, "mqtt-broker")).isTrue();
        assertThat(up(health, "simulator")).isTrue();
    }

    @Test
    @Requirement("HE-486")
    void the_database_is_down_when_its_check_fails_and_the_others_stay_up() {
        FakeComponents components = new FakeComponents();
        components.databaseUp = false;

        PlatformHealth health = service(components, List.of()).check();

        assertThat(up(health, "database")).isFalse();
        assertThat(up(health, "mqtt-broker")).isTrue();
        assertThat(up(health, "simulator")).isTrue();
    }

    @Test
    @Requirement("HE-486")
    void the_broker_is_down_when_the_telemetry_subscriber_is_not_subscribed() {
        FakeComponents components = new FakeComponents();
        components.brokerSubscribed = false;

        PlatformHealth health = service(components, List.of()).check();

        assertThat(up(health, "mqtt-broker")).isFalse();
        assertThat(up(health, "database")).isTrue();
    }

    @Test
    @Requirement("HE-486")
    void the_simulator_is_down_when_no_telemetry_has_arrived() {
        FakeComponents components = new FakeComponents();
        components.lastTelemetryAt = Optional.empty();

        PlatformHealth health = service(components, List.of()).check();

        assertThat(up(health, "simulator")).isFalse();
    }

    @Test
    @Requirement("HE-486")
    void the_simulator_is_up_when_its_last_telemetry_is_less_than_a_minute_old() {
        FakeComponents components = new FakeComponents();
        components.lastTelemetryAt = Optional.of(NOW.minusSeconds(59));

        PlatformHealth health = service(components, List.of()).check();

        assertThat(up(health, "simulator")).isTrue();
    }

    @Test
    @Requirement("HE-486")
    void the_simulator_is_down_when_its_last_telemetry_is_exactly_a_minute_old() {
        FakeComponents components = new FakeComponents();
        components.lastTelemetryAt = Optional.of(NOW.minusSeconds(60));

        PlatformHealth health = service(components, List.of()).check();

        assertThat(up(health, "simulator")).isFalse();
    }

    @Test
    @Requirement("HE-486")
    void counts_the_accounts_of_each_role_and_shows_zero_for_a_role_without_accounts() {
        List<UserAccount> accounts =
                List.of(account(1L, Role.COURIER), account(2L, Role.COURIER), account(3L, Role.ADMIN));

        PlatformHealth health = service(new FakeComponents(), accounts).check();

        assertThat(health.accountsByRole())
                .containsEntry(Role.COURIER, 2L)
                .containsEntry(Role.ADMIN, 1L)
                .containsEntry(Role.CHAIN_MANAGER, 0L)
                .hasSize(Role.values().length);
    }
}
