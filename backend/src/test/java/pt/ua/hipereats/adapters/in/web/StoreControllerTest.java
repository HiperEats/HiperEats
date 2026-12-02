package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pt.ua.hipereats.application.port.in.AccountStatusQuery;
import pt.ua.hipereats.application.port.in.StoreQuery;
import pt.ua.hipereats.application.port.in.StoreSummary;

/**
 * The stores of the platform, for the forms of the admin (HE-267: the store of a new account) and
 * the operator (registering scooters).
 */
@WebMvcTest(StoreController.class)
@Import({SecurityConfiguration.class, ActiveAccountTokenValidator.class})
class StoreControllerTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private AccountStatusQuery accountStatus;

    @MockitoBean
    private StoreQuery stores;

    private static JwtRequestPostProcessor userWith(String role) {
        return jwt().jwt(token -> token.claim("email", "user@example.test"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "OPERATOR"})
    @Requirement("HE-35")
    void whenAnAdminOrOperatorAsksForTheStores_thenEachOneIsListedWithItsIdAndName(String role) {
        given(stores.listStores()).willReturn(List.of(new StoreSummary(1L, "Aveiro"), new StoreSummary(2L, "Ílhavo")));

        assertThat(mvc.get().uri("/api/v1/stores").with(userWith(role)).exchange()).hasStatusOk()
                .bodyJson().isStrictlyEqualTo("""
                        [{"id": 1, "name": "Aveiro"}, {"id": 2, "name": "Ílhavo"}]
                        """);
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "TECHNICIAN", "CHAIN_MANAGER"})
    @Requirement("HE-35")
    void whenAnotherRoleAsksForTheStores_thenItIsForbidden(String role) {
        assertThat(mvc.get().uri("/api/v1/stores").with(userWith(role)).exchange()).hasStatus(HttpStatus.FORBIDDEN);
        then(stores).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-35")
    void whenNoTokenIsSent_thenTheStoresAreNotListed() {
        assertThat(mvc.get().uri("/api/v1/stores").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
        then(stores).shouldHaveNoInteractions();
    }
}
