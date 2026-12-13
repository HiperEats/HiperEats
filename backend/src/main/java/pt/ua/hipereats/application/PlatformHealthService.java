package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.PlatformHealth.ComponentStatus;
import pt.ua.hipereats.application.port.in.ListAccountsQuery;
import pt.ua.hipereats.application.port.in.PlatformHealthQuery;
import pt.ua.hipereats.application.port.out.PlatformComponents;
import pt.ua.hipereats.domain.account.Role;

/**
 * The health page of the admin (HE-486). The backend is up when it answers this query; the database
 * and the broker are checked; the simulator is up when its telemetry arrived less than a minute ago,
 * since the simulator publishes it all the time.
 */
@Service
public class PlatformHealthService implements PlatformHealthQuery {

    /** A simulator whose last telemetry is this old or older is down. */
    static final Duration TELEMETRY_MAX_AGE = Duration.ofMinutes(1);

    private final PlatformComponents components;
    private final ListAccountsQuery accounts;
    private final Clock clock;

    public PlatformHealthService(PlatformComponents components, ListAccountsQuery accounts, Clock clock) {
        this.components = components;
        this.accounts = accounts;
        this.clock = clock;
    }

    @Override
    public PlatformHealth check() {
        List<ComponentStatus> statuses = List.of(
                new ComponentStatus("backend", true),
                new ComponentStatus("database", components.databaseUp()),
                new ComponentStatus("mqtt-broker", components.brokerSubscribed()),
                new ComponentStatus("simulator", simulatorUp()));
        return new PlatformHealth(statuses, countByRole());
    }

    private boolean simulatorUp() {
        Instant now = clock.instant();
        return components
                .lastTelemetryAt()
                .map(at -> Duration.between(at, now).compareTo(TELEMETRY_MAX_AGE) < 0)
                .orElse(false);
    }

    private Map<Role, Long> countByRole() {
        Map<Role, Long> counts = new EnumMap<>(Role.class);
        for (Role role : Role.values()) {
            counts.put(role, 0L);
        }
        accounts.listAccounts().forEach(account -> counts.merge(account.role(), 1L, Long::sum));
        return counts;
    }
}
