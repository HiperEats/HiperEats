package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import pt.ua.hipereats.application.AccountNotFoundException;
import pt.ua.hipereats.application.CannotDeactivateLastAdminException;
import pt.ua.hipereats.application.CannotDeactivateOwnAccountException;
import pt.ua.hipereats.application.EmailAlreadyUsedException;
import pt.ua.hipereats.application.IdentityProviderUnavailableException;
import pt.ua.hipereats.application.PasswordRejectedException;
import pt.ua.hipereats.application.port.in.AccountStatusQuery;
import pt.ua.hipereats.application.port.in.ChangeAccountStatusUseCase;
import pt.ua.hipereats.application.port.in.CreateAccountUseCase;
import pt.ua.hipereats.application.port.in.ListAccountsQuery;
import pt.ua.hipereats.application.port.in.NewAccount;
import pt.ua.hipereats.domain.account.InvalidAccountException;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;
import pt.ua.hipereats.domain.fleet.StoreNotFoundException;

/**
 * Deactivating accounts through {@code PATCH /api/v1/users/{id}} (HE-36). Requests carry a mock
 * token with the email claim, as Keycloak's tokens do (HE-195); the real tokens are tested in
 * {@code AuthenticationIT}.
 */
@WebMvcTest(UserController.class)
@Import({SecurityConfiguration.class, ActiveAccountTokenValidator.class})
class UserControllerTest {

    private static final String SOFIA = "sofia@example.test";

    @Autowired
    private MockMvcTester mvc;

    /** Replaces the decoder that would fetch the keys of a real Keycloak. */
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ListAccountsQuery listAccounts;

    @MockitoBean
    private ChangeAccountStatusUseCase changeStatus;

    @MockitoBean
    private AccountStatusQuery accountStatus;

    @MockitoBean
    private CreateAccountUseCase createAccount;

    private static final String RITA_AT_AVEIRO = """
            {"email": "rita@example.test", "name": "Rita Silva", "role": "COURIER", "storeId": 1,
             "password": "Secret-123"}""";

    private MvcTestResult create(String json, JwtRequestPostProcessor user) {
        return mvc.post()
                .uri("/api/v1/users")
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    /** A request from Sofia with this role, without signing a real token. */
    private static JwtRequestPostProcessor sofiaAs(String role) {
        return jwt().jwt(token ->
                        token.subject("518ab527-6b7e-4fe0-87fe-a9f516d6471c").claim("email", SOFIA))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private MvcTestResult patch(long id, String json, JwtRequestPostProcessor user) {
        return mvc.patch()
                .uri("/api/v1/users/{id}", id)
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    private MvcTestResult deactivate(long id) {
        return patch(id, "{\"active\": false}", sofiaAs("ADMIN"));
    }

    @Test
    @Requirement("HE-36")
    void whenAdminDeactivatesAnAccount_thenTheAccountIsReturnedInactive() {
        given(changeStatus.setActive(7L, false, SOFIA))
                .willReturn(new UserAccount(
                        7L, "rita@example.test", Role.COURIER, false, Instant.parse("2026-11-28T10:00:00Z")));

        MvcTestResult result = deactivate(7L);

        assertThat(result).hasStatusOk().bodyJson().extractingPath("$.active").isEqualTo(false);
        assertThat(result).bodyJson().extractingPath("$.email").isEqualTo("rita@example.test");
    }

    @Test
    @Requirement("HE-36")
    void whenActiveIsMissing_thenBadRequestAndNothingChanges() {
        MvcTestResult result = patch(7L, "{}", sofiaAs("ADMIN"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(changeStatus).should(never()).setActive(anyLong(), anyBoolean(), anyString());
    }

    @Test
    @Requirement("HE-36")
    void whenAccountDoesNotExist_thenNotFound() {
        given(changeStatus.setActive(99L, false, SOFIA)).willThrow(new AccountNotFoundException(99L));

        assertThat(deactivate(99L)).hasStatus(HttpStatus.NOT_FOUND).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-36")
    void whenAdminDeactivatesTheirOwnAccount_thenTheRuleRefusesIt() {
        given(changeStatus.setActive(1L, false, SOFIA)).willThrow(new CannotDeactivateOwnAccountException());

        assertThat(deactivate(1L))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-36")
    void whenTheLastActiveAdminWouldBeDeactivated_thenTheRuleRefusesIt() {
        given(changeStatus.setActive(2L, false, SOFIA)).willThrow(new CannotDeactivateLastAdminException());

        assertThat(deactivate(2L))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-36")
    void whenUserIsNotAnAdmin_thenForbiddenAndNothingChanges() {
        MvcTestResult result = patch(7L, "{\"active\": false}", sofiaAs("OPERATOR"));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(changeStatus).should(never()).setActive(anyLong(), anyBoolean(), anyString());
    }

    @Test
    @Requirement("HE-36")
    void whenTheAccountCannotBeCheckedBecauseTheDatabaseIsDown_thenServiceUnavailableWithAProblemDetail() {
        // What ActiveAccountTokenValidator throws when the database is down (ActiveAccountTokenValidatorTest).
        given(jwtDecoder.decode("sofia-token"))
                .willThrow(new AccountCheckUnavailableException(
                        new DataAccessResourceFailureException("Connection refused")));

        MvcTestResult result = mvc.get()
                .uri("/api/v1/users")
                .header("Authorization", "Bearer sofia-token")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-28")
    void whenTheKeysOfTheRealmCannotBeFetchedFromKeycloak_thenServiceUnavailableWithAProblemDetail() {
        // What NimbusJwtDecoder throws when Keycloak is down while it fetches the realm keys.
        given(jwtDecoder.decode("sofia-token"))
                .willThrow(new JwtException(
                        "An error occurred while attempting to decode the Jwt: Couldn't retrieve remote JWK set"));

        MvcTestResult result = mvc.get()
                .uri("/api/v1/users")
                .header("Authorization", "Bearer sofia-token")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).headers().containsHeader("Retry-After");
    }

    @Test
    @Requirement("HE-28")
    void whenTheTokenIsInvalid_thenUnauthorizedAndNotServiceUnavailable() {
        given(jwtDecoder.decode("forged-token"))
                .willThrow(new BadJwtException("Signed JWT rejected: Invalid signature"));

        MvcTestResult result = mvc.get()
                .uri("/api/v1/users")
                .header("Authorization", "Bearer forged-token")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @Requirement("HE-35")
    void whenAdminCreatesAnAccount_thenCreatedWithItsLocation() {
        given(createAccount.createAccount(
                        new NewAccount("rita@example.test", "Rita Silva", Role.COURIER, 1L, "Secret-123")))
                .willReturn(new UserAccount(12L, "rita@example.test", "Rita Silva", Role.COURIER, 1L, true, null));

        MvcTestResult result = create(RITA_AT_AVEIRO, sofiaAs("ADMIN"));

        assertThat(result).hasStatus(HttpStatus.CREATED).hasHeader("Location", "http://localhost/api/v1/users/12");
        assertThat(result).bodyJson().extractingPath("$.id").isEqualTo(12);
        assertThat(result).bodyJson().extractingPath("$.name").isEqualTo("Rita Silva");
        assertThat(result).bodyJson().extractingPath("$.storeId").isEqualTo(1);
        assertThat(result).bodyJson().doesNotHavePath("$.password");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PILOT", "", "courier "})
    @Requirement("HE-35")
    void whenTheRoleIsUnknown_thenBadRequestAndNothingIsCreated(String role) {
        MvcTestResult result = create(RITA_AT_AVEIRO.replace("\"COURIER\"", "\"" + role + "\""), sofiaAs("ADMIN"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(createAccount).should(never()).createAccount(any());
    }

    @Test
    @Requirement("HE-35")
    void whenTheRoleIsWrittenInLowerCase_thenItIsAccepted() {
        given(createAccount.createAccount(any()))
                .willReturn(new UserAccount(12L, "rita@example.test", "Rita Silva", Role.COURIER, 1L, true, null));

        assertThat(create(RITA_AT_AVEIRO.replace("\"COURIER\"", "\"courier\""), sofiaAs("ADMIN")))
                .hasStatus(HttpStatus.CREATED);
        then(createAccount)
                .should()
                .createAccount(new NewAccount("rita@example.test", "Rita Silva", Role.COURIER, 1L, "Secret-123"));
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(new InvalidAccountException("A COURIER account needs a store"), HttpStatus.BAD_REQUEST),
                Arguments.of(new PasswordRejectedException("invalidPasswordMinLengthMessage"), HttpStatus.BAD_REQUEST),
                Arguments.of(new StoreNotFoundException(99L), HttpStatus.NOT_FOUND),
                Arguments.of(new EmailAlreadyUsedException("rita@example.test"), HttpStatus.CONFLICT),
                Arguments.of(
                        new IdentityProviderUnavailableException("Keycloak could not be reached"),
                        HttpStatus.SERVICE_UNAVAILABLE));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    @Requirement("HE-35")
    void whenTheAccountIsRefused_thenTheStatusOfTheRefusalWithAProblemDetail(
            RuntimeException refusal, HttpStatus status) {
        given(createAccount.createAccount(any())).willThrow(refusal);

        assertThat(create(RITA_AT_AVEIRO, sofiaAs("ADMIN")))
                .hasStatus(status)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-35")
    void whenUserIsNotAnAdmin_thenCreatingAnAccountIsForbidden() {
        assertThat(create(RITA_AT_AVEIRO, sofiaAs("OPERATOR"))).hasStatus(HttpStatus.FORBIDDEN);
        then(createAccount).should(never()).createAccount(any());
    }

    @Test
    @Requirement("HE-35")
    void whenNoTokenIsSent_thenCreatingAnAccountIsUnauthorized() {
        MvcTestResult result = mvc.post()
                .uri("/api/v1/users")
                .contentType(MediaType.APPLICATION_JSON)
                .content(RITA_AT_AVEIRO)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        then(createAccount).should(never()).createAccount(any());
    }

    @Test
    @Requirement("HE-35")
    void whenKeycloakIsDownWhileCreatingAnAccount_thenTheMessageIsAboutCreatingAccounts() {
        given(createAccount.createAccount(any()))
                .willThrow(new IdentityProviderUnavailableException("Keycloak could not be reached"));

        assertThat(create(RITA_AT_AVEIRO, sofiaAs("ADMIN")))
                .bodyJson()
                .extractingPath("$.detail")
                .isEqualTo("Accounts cannot be created right now. Try again in a few seconds.");
    }
}
