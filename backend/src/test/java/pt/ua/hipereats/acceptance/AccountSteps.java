package pt.ua.hipereats.acceptance;

import io.cucumber.java.Before;
import io.cucumber.java.ParameterType;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.test.web.servlet.client.RestTestClient.ResponseSpec;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.TestAccounts;
import pt.ua.hipereats.domain.account.Role;

/**
 * Steps about accounts and logging in (HE-28, reused by HE-35 and HE-36), and creating accounts (HE-35). Accounts are created
 * directly, on the platform and in Keycloak ({@link TestAccounts}); logging in and every request go
 * through the REST API.
 */
public class AccountSteps {

    private final RestTestClient client;
    private final TestAccounts accounts;
    private final FleetTestData fleet;
    /** The stores of the scenario, by name; a name not here is a store that does not exist. */
    private final Map<String, Long> stores = new HashMap<>();

    private ResponseSpec response;
    private String accessToken;
    /** The email of the user who logged in last with "a user logged in with the role ...". */
    private String loggedInEmail;
    /** The token of the admin of the scenario, kept when another role logs in after it. */
    private String adminToken;
    /** Tokens of the named users who logged in during the scenario. */
    private final Map<String, String> tokensByEmail = new HashMap<>();

    public AccountSteps(RestTestClient client, TestAccounts accounts, DataSource dataSource) {
        this.client = client;
        this.accounts = accounts;
        this.fleet = new FleetTestData(dataSource);
    }

    /** Every scenario starts without accounts: the database and Keycloak are shared by the whole run. */
    @Before
    public void deleteAllAccounts() {
        accounts.deleteAll();
    }

    /** "courier", "chain manager", ... as written in the features. */
    @ParameterType("admin|courier|operator|technician|chain manager")
    public Role role(String name) {
        return Role.valueOf(name.toUpperCase(Locale.ROOT).replace(' ', '_'));
    }

    private void createAccount(String email, String password, Role role) {
        accounts.create(email, password, role);
    }

    private ResponseSpec logIn(String email, String password) {
        return client.post()
                .uri("/api/v1/sessions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", password))
                .exchange();
    }

    @Given("an active {role} account {string} with password {string}")
    public void anActiveAccountWithPassword(Role role, String email, String password) {
        createAccount(email, password, role);
    }

    @Given("a user logged in with the role {role}")
    public void aUserLoggedInWithTheRole(Role role) {
        String email = role.name().toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID() + "@example.test";
        createAccount(email, "Secret-123", role);
        loggedInEmail = email;
        accessToken = tokenOf(email, "Secret-123");
        if (role == Role.ADMIN) {
            adminToken = accessToken;
        }
    }

    /**
     * Logs in a new courier who works at this store (HE-35: the store is on the account). Its token is
     * the one {@link #accessToken()} gives to the steps of every feature.
     */
    public void aCourierOfTheStoreIsLoggedIn(long storeId) {
        String email = "courier-" + UUID.randomUUID() + "@example.test";
        accounts.create(email, Role.COURIER, storeId);
        loggedInEmail = email;
        accessToken = tokenOf(email, TestAccounts.PASSWORD);
    }

    private String tokenOf(String email, String password) {
        return logIn(email, password)
                .expectStatus()
                .isOk()
                .returnResult(SessionBody.class)
                .getResponseBody()
                .accessToken();
    }

    /** The id of an account, as the admin sees it in the list of accounts. */
    private long idOf(String email) {
        UserBody[] users = client.get()
                .uri("/api/v1/users")
                .header("Authorization", "Bearer " + adminToken)
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(UserBody[].class)
                .getResponseBody();
        return Arrays.stream(users)
                .filter(u -> u.email().equals(email))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No account " + email))
                .id();
    }

    private ResponseSpec deactivate(String email, String token) {
        return client.patch()
                .uri("/api/v1/users/{id}", idOf(email))
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("active", false))
                .exchange();
    }

    @Given("{string} is logged in with password {string}")
    public void isLoggedInWithPassword(String email, String password) {
        tokensByEmail.put(email, tokenOf(email, password));
    }

    @When("the admin deactivates the account {string}")
    public void theAdminDeactivatesTheAccount(String email) {
        deactivate(email, adminToken)
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.active")
                .isEqualTo(false);
    }

    @When("the user tries to deactivate the account {string}")
    public void theUserTriesToDeactivateTheAccount(String email) {
        response = deactivate(email, accessToken);
    }

    @Then("{string} cannot log in with password {string}")
    public void cannotLogInWithPassword(String email, String password) {
        logIn(email, password)
                .expectStatus()
                .isUnauthorized()
                .expectBody()
                .jsonPath("$.accessToken")
                .doesNotExist();
    }

    @Then("{string} can still log in with password {string}")
    public void canStillLogInWithPassword(String email, String password) {
        logIn(email, password).expectStatus().isOk();
    }

    @Then("the access token of {string} is no longer accepted")
    public void theAccessTokenIsNoLongerAccepted(String email) {
        // Without this check a missing token would be sent as "Bearer null", refused for being
        // malformed, and the step would pass without testing the deactivation.
        String token = tokensByEmail.get(email);
        if (token == null) {
            throw new AssertionError(
                    "No token of " + email + ": log in first with \"" + email + " is logged in with password ...\"");
        }
        client.get()
                .uri("/api/v1/users")
                .header("Authorization", "Bearer " + token)
                .exchange()
                .expectStatus()
                .isUnauthorized();
    }

    /** The response of another feature's step, for the generic checks here ("the request is forbidden"). */
    void lastResponse(ResponseSpec response) {
        this.response = response;
    }

    /** The token of the user who logged in last in the scenario, for the steps of other features. */
    public String accessToken() {
        return accessToken;
    }

    /** The email of the logged-in user, for the steps that arrange data of that account. */
    public String loggedInEmail() {
        return loggedInEmail;
    }

    @When("{string} logs in with password {string}")
    public void logsInWithPassword(String email, String password) {
        response = logIn(email, password);
    }

    @When("a client asks for the scooters without logging in")
    public void aClientAsksForTheScootersWithoutLoggingIn() {
        response = client.get().uri("/api/v1/scooters").exchange();
    }

    @When("the user tries to list the user accounts")
    public void theUserTriesToListTheUserAccounts() {
        response = client.get()
                .uri("/api/v1/users")
                .header("Authorization", "Bearer " + accessToken)
                .exchange();
    }

    @When("the user tries to change the rules of use")
    public void theUserTriesToChangeTheRulesOfUse() {
        response = client.put()
                .uri("/api/v1/rules")
                .header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("reservationValidityMinutes", 10, "lowBatteryAlertLevelPercent", 15))
                .exchange();
    }

    @Then("the login succeeds with the role {role}")
    public void theLoginSucceedsWithTheRole(Role role) {
        response.expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.role")
                .isEqualTo(role.name())
                .jsonPath("$.tokenType")
                .isEqualTo("Bearer")
                .jsonPath("$.accessToken")
                .isNotEmpty()
                .jsonPath("$.expiresAt")
                .isNotEmpty();
    }

    @Then("the login is refused")
    public void theLoginIsRefused() {
        response.expectStatus()
                .isUnauthorized()
                .expectBody()
                .jsonPath("$.accessToken")
                .doesNotExist();
    }

    @Then("the request is refused as not authenticated")
    public void theRequestIsRefusedAsNotAuthenticated() {
        response.expectStatus().isUnauthorized();
    }

    @Then("the request is {word}")
    public void theRequestIs(String result) {
        switch (result) {
            case "allowed" -> response.expectStatus().is2xxSuccessful();
            case "forbidden" -> response.expectStatus().isEqualTo(HttpStatus.FORBIDDEN);
            default -> throw new IllegalArgumentException("Unknown result: " + result);
        }
    }

    // Creating accounts (HE-35). The status code of each refusal is checked here, the feature
    // only says why the account is refused.

    /** The status code of each reason an account is refused for (HE-35 acceptance criteria). */
    private static final Map<String, HttpStatus> REFUSALS = Map.of(
            "the role needs a store", HttpStatus.BAD_REQUEST,
            "the email is not valid", HttpStatus.BAD_REQUEST,
            "the role does not exist", HttpStatus.BAD_REQUEST,
            "the password does not meet the policy", HttpStatus.BAD_REQUEST,
            "the email is already in use", HttpStatus.CONFLICT,
            "the store does not exist", HttpStatus.NOT_FOUND);

    /** An id that no store has. */
    private static final long NO_STORE = Long.MAX_VALUE;

    @Given("a store {string}")
    public void aStore(String name) {
        stores.put(name, fleet.createStore(name, 20));
    }

    private ResponseSpec createAccount(String token, String email, String role, String store, String password) {
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("name", "New user");
        body.put("role", role);
        body.put("storeId", store == null ? null : stores.getOrDefault(store, NO_STORE));
        body.put("password", password);
        return client.post()
                .uri("/api/v1/users")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .exchange();
    }

    @When("the admin creates an account for {string} with the role {role} at store {string}")
    public void theAdminCreatesAnAccountAtStore(String email, Role role, String store) {
        response = createAccount(adminToken, email, role.name(), store, TestAccounts.PASSWORD);
    }

    @When("the admin creates an account for {string} with the role {role} and no store")
    public void theAdminCreatesAnAccountWithNoStore(String email, Role role) {
        response = createAccount(adminToken, email, role.name(), null, TestAccounts.PASSWORD);
    }

    @When(
            "the admin creates an account for {string} with the role {role} at store {string} and the initial password {string}")
    public void theAdminCreatesAnAccountWithPassword(String email, Role role, String store, String password) {
        response = createAccount(adminToken, email, role.name(), store, password);
    }

    @Given(
            "the admin created an account for {string} with the role {role} at store {string} and the initial password {string}")
    public void theAdminCreatedAnAccount(String email, Role role, String store, String password) {
        createAccount(adminToken, email, role.name(), store, password)
                .expectStatus()
                .isCreated();
    }

    @When("the admin creates an account for {string} with the unknown role {string} at store {string}")
    public void theAdminCreatesAnAccountWithAnUnknownRole(String email, String role, String store) {
        response = createAccount(adminToken, email, role, store, TestAccounts.PASSWORD);
    }

    @When("the user creates an account for {string} with the role {role} at store {string}")
    public void theUserCreatesAnAccount(String email, Role role, String store) {
        response = createAccount(accessToken, email, role.name(), store, TestAccounts.PASSWORD);
    }

    @Given("an account for {string} already exists")
    public void anAccountAlreadyExists(String email) {
        createAccount(email, TestAccounts.PASSWORD, Role.COURIER);
    }

    @Then("the account is created with the role {role}")
    public void theAccountIsCreatedWithTheRole(Role role) {
        response.expectStatus()
                .isCreated()
                .expectHeader()
                .exists("Location")
                .expectBody()
                .jsonPath("$.role")
                .isEqualTo(role.name())
                .jsonPath("$.active")
                .isEqualTo(true);
    }

    @Then("the account belongs to store {string}")
    public void theAccountBelongsToStore(String store) {
        response.expectBody().jsonPath("$.storeId").isEqualTo(stores.get(store));
    }

    @Then("the account belongs to no store")
    public void theAccountBelongsToNoStore() {
        response.expectBody().jsonPath("$.storeId").isEmpty();
    }

    @Then("the account is refused because {}")
    public void theAccountIsRefusedBecause(String reason) {
        HttpStatus status = REFUSALS.get(reason);
        if (status == null) {
            throw new IllegalArgumentException("Unknown reason: " + reason);
        }
        response.expectStatus()
                .isEqualTo(status)
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }

    /** The part of the login response the steps need. */
    record SessionBody(String accessToken) {}

    /** The part of an account in the list that the steps need. */
    record UserBody(long id, String email) {}
}
