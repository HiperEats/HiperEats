package pt.ua.hipereats.application;

import java.util.List;
import java.util.Map;
import pt.ua.hipereats.domain.account.Role;

/**
 * The health of the platform for the admin (HE-486).
 *
 * @param components each component of the platform with whether it is up, in the order backend, database,
 *                   mqtt-broker, simulator
 * @param accountsByRole the number of accounts of each role, zero for a role without accounts
 */
public record PlatformHealth(List<ComponentStatus> components, Map<Role, Long> accountsByRole) {

    /** One component of the platform: its name and whether it is up. */
    public record ComponentStatus(String name, boolean up) {}
}
