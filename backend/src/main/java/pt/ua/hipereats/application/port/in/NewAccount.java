package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.account.Role;

/**
 * An account an admin creates (HE-35), with the initial password of its identity.
 *
 * @param storeId the store of a courier or technician; null for the other roles
 */
public record NewAccount(String email, String name, Role role, Long storeId, String password) {

    /** Never prints the password. */
    @Override
    public String toString() {
        return "NewAccount[email=" + email + ", name=" + name + ", role=" + role + ", storeId=" + storeId + "]";
    }
}
