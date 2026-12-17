package pt.ua.hipereats;

import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import pt.ua.hipereats.adapters.out.identity.KeycloakProperties;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * Arranges accounts for the integration and acceptance tests (HE-195): each account exists both on
 * the platform (role, status) and in Keycloak (identity, password), as in the application, and its
 * tokens are real Keycloak tokens.
 *
 * <p>Every test of the run shares one database and one Keycloak; {@link #deleteAll()} empties both.
 */
public class TestAccounts {

    /** The password of the accounts created without one. */
    public static final String PASSWORD = "Secret-123";

    private final UserAccountRepository accounts;
    private final IdentityProvider identityProvider;
    private final KeycloakProperties keycloak;
    private final JdbcClient jdbc;
    private final RestClient http;

    public TestAccounts(
            UserAccountRepository accounts,
            IdentityProvider identityProvider,
            KeycloakProperties keycloak,
            JdbcClient jdbc) {
        this.accounts = accounts;
        this.identityProvider = identityProvider;
        this.keycloak = keycloak;
        this.jdbc = jdbc;
        this.http = RestClient.create();
    }

    /** An active account with the default password. */
    public UserAccount create(String email, Role role) {
        return create(email, PASSWORD, role);
    }

    /** An active account: its identity in Keycloak, then its role on the platform. */
    public UserAccount create(String email, String password, Role role) {
        identityProvider.register(UserAccount.normalizeEmail(email), password);
        return accounts.save(UserAccount.newAccount(email, role));
    }

    /** An active account of a courier or a technician who works at this store (HE-35), with the default password. */
    public UserAccount create(String email, Role role, long storeId) {
        identityProvider.register(UserAccount.normalizeEmail(email), PASSWORD);
        return accounts.save(UserAccount.newAccount(email, "Test user", role, storeId));
    }

    /** A fresh Keycloak access token of an account created with the default password. */
    public String tokenOf(UserAccount account) {
        return tokenOf(account.email(), PASSWORD);
    }

    public String tokenOf(String email, String password) {
        return identityProvider
                .authenticate(UserAccount.normalizeEmail(email), password)
                .value();
    }

    /** Deletes every account of the platform and every user of the Keycloak realm. */
    public void deleteAll() {
        // An assigned ticket refers to its technician (HE-202), and the platform never deletes an account
        // that is referred to, so the tickets of the technicians go first. A damage charge refers to its ticket and
        // the database keeps the ticket while the charge exists (HE-203), so the charges of those tickets go first.
        jdbc.sql("DELETE FROM charges WHERE maintenance_ticket_id IN"
                        + " (SELECT id FROM maintenance_tickets WHERE technician_id IS NOT NULL)")
                .update();
        jdbc.sql("DELETE FROM maintenance_tickets WHERE technician_id IS NOT NULL")
                .update();
        jdbc.sql("DELETE FROM user_accounts").update();
        String token = serviceAccountToken();
        // Keycloak leaves the service accounts out of this list.
        List<Map<String, Object>> users = http.get()
                .uri(keycloak.usersUri() + "?max=10000&briefRepresentation=true")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        for (Map<String, Object> user : users == null ? List.<Map<String, Object>>of() : users) {
            http.delete()
                    .uri(keycloak.usersUri() + "/" + user.get("id"))
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .toBodilessEntity();
        }
    }

    private String serviceAccountToken() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", keycloak.clientId());
        form.add("client_secret", keycloak.clientSecret());
        Map<String, Object> answer = http.post()
                .uri(keycloak.tokenUri())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return (String) answer.get("access_token");
    }
}
