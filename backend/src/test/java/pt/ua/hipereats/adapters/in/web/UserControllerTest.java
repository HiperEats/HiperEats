package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import pt.ua.hipereats.application.AccountNotFoundException;
import pt.ua.hipereats.application.CannotDeactivateLastAdminException;
import pt.ua.hipereats.application.CannotDeactivateOwnAccountException;
import pt.ua.hipereats.application.port.in.AccountStatusQuery;
import pt.ua.hipereats.application.port.in.ChangeAccountStatusUseCase;
import pt.ua.hipereats.application.port.in.ListAccountsQuery;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * Deactivating accounts through {@code PATCH /api/v1/users/{id}} (HE-36). The token validator is
 * loaded too, so that a request with a real signed token goes through the account check.
 */
@WebMvcTest(UserController.class)
@Import({SecurityConfiguration.class, ActiveAccountTokenValidator.class})
class UserControllerTest {

    private static final String SOFIA = "sofia@example.test";

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JwtEncoder encoder;

    @MockitoBean
    private ListAccountsQuery listAccounts;

    @MockitoBean
    private ChangeAccountStatusUseCase changeStatus;

    @MockitoBean
    private AccountStatusQuery accountStatus;

    /** A request from Sofia with this role, without signing a real token. */
    private static JwtRequestPostProcessor sofiaAs(String role) {
        return jwt().jwt(token -> token.subject(SOFIA)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private MvcTestResult patch(long id, String json, JwtRequestPostProcessor user) {
        return mvc.patch().uri("/api/v1/users/{id}", id)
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
        given(changeStatus.setActive(7L, false, SOFIA)).willReturn(new UserAccount(
                7L, "rita@example.test", "{noop}x", Role.COURIER, false, Instant.parse("2026-11-28T10:00:00Z")));

        MvcTestResult result = deactivate(7L);

        assertThat(result).hasStatusOk()
                .bodyJson().extractingPath("$.active").isEqualTo(false);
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

        assertThat(deactivate(99L)).hasStatus(HttpStatus.NOT_FOUND)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-36")
    void whenAdminDeactivatesTheirOwnAccount_thenTheRuleRefusesIt() {
        given(changeStatus.setActive(1L, false, SOFIA)).willThrow(new CannotDeactivateOwnAccountException());

        assertThat(deactivate(1L)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-36")
    void whenTheLastActiveAdminWouldBeDeactivated_thenTheRuleRefusesIt() {
        given(changeStatus.setActive(2L, false, SOFIA)).willThrow(new CannotDeactivateLastAdminException());

        assertThat(deactivate(2L)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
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
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(SOFIA).claim("role", "ADMIN")
                .issuedAt(now).expiresAt(now.plusSeconds(600)).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        given(accountStatus.acceptsToken(eq(SOFIA), any()))
                .willThrow(new DataAccessResourceFailureException("Connection refused"));

        MvcTestResult result = mvc.get().uri("/api/v1/users")
                .header("Authorization", "Bearer " + token)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.SERVICE_UNAVAILABLE)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }
}
