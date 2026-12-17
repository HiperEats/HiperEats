package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pt.ua.hipereats.application.OrderNotFoundException;
import pt.ua.hipereats.application.OrderOfAnotherStoreException;
import pt.ua.hipereats.application.port.in.AvailableScooter;
import pt.ua.hipereats.application.port.in.AvailableScootersQuery;
import pt.ua.hipereats.application.port.in.ChangeScooterStateUseCase;
import pt.ua.hipereats.application.port.in.RegisterScooterCommand;
import pt.ua.hipereats.application.port.in.RegisterScooterUseCase;
import pt.ua.hipereats.application.port.in.RetireScooterUseCase;
import pt.ua.hipereats.application.port.in.ScooterQuery;
import pt.ua.hipereats.application.port.in.UnacknowledgedUnlocksQuery;
import pt.ua.hipereats.application.port.out.UnacknowledgedUnlock;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterCodeAlreadyUsedException;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterStateChangeRefusedException;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.fleet.StoreAtCapacityException;
import pt.ua.hipereats.domain.fleet.StoreNotFoundException;

@WebMvcTest(ScooterController.class)
@Import(SecurityConfiguration.class)
class ScooterControllerTest {

    private static final String REGISTER_AV01 = """
            {"code": "AV-01", "type": "STANDARD", "storeId": 1}
            """;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private RegisterScooterUseCase registerScooter;

    @MockitoBean
    private ScooterQuery scooterQuery;

    @MockitoBean
    private AvailableScootersQuery availableScooters;

    @MockitoBean
    private ChangeScooterStateUseCase changeScooterState;

    @MockitoBean
    private RetireScooterUseCase retireScooter;

    @MockitoBean
    private UnacknowledgedUnlocksQuery unacknowledgedUnlocks;

    /** A request authenticated as a user with this role, without signing a real token. */
    private static JwtRequestPostProcessor loggedInAs(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private MvcTestResult post(String json) {
        return post(json, loggedInAs("OPERATOR"));
    }

    private MvcTestResult post(String json, JwtRequestPostProcessor user) {
        return mvc.post()
                .uri("/api/v1/scooters")
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    /** Invalid input is answered with a ProblemDetail and never reaches the use case. */
    private void assertBadRequest(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(registerScooter).should(never()).register(any());
    }

    @Test
    @Requirement("HE-29")
    void whenScooterIsRegistered_thenCreatedWithItsLocation() {
        given(registerScooter.register(any()))
                .willReturn(new Scooter("AV-08", ScooterType.LONG_RANGE, ScooterState.INACTIVE, 1L));

        MvcTestResult result = post("""
                {"code": "AV-08", "type": "LONG_RANGE", "storeId": 1}
                """);

        assertThat(result)
                .hasStatus(HttpStatus.CREATED)
                .headers()
                .hasValue(HttpHeaders.LOCATION, "/api/v1/scooters/AV-08");
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                {"code": "AV-08", "type": "LONG_RANGE", "state": "INACTIVE", "storeId": 1}
                """);
        then(registerScooter).should().register(new RegisterScooterCommand("AV-08", ScooterType.LONG_RANGE, 1L));
    }

    @Test
    @Requirement("HE-29")
    @DisplayName("BR13: registration at a store at capacity is refused naming the rule")
    void whenStoreIsAtCapacity_thenUnprocessableNamingBR13() {
        given(registerScooter.register(any())).willThrow(new StoreAtCapacityException(1L, 10));

        MvcTestResult result = post(REGISTER_AV01);

        assertThat(result)
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.rule").isEqualTo("BR13");
    }

    @Test
    @Requirement("HE-29")
    void whenStoreDoesNotExist_thenNotFound() {
        given(registerScooter.register(any())).willThrow(new StoreNotFoundException(1L));

        assertThat(post(REGISTER_AV01))
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-29")
    void whenCodeIsAlreadyUsed_thenConflict() {
        given(registerScooter.register(any())).willThrow(new ScooterCodeAlreadyUsedException("AV-01"));

        assertThat(post(REGISTER_AV01))
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-29")
    void whenCodeIsMissing_thenBadRequest() {
        assertBadRequest(post("""
                {"type": "STANDARD", "storeId": 1}
                """));
    }

    @Test
    @Requirement("HE-29")
    void whenCodeIsBlank_thenBadRequest() {
        assertBadRequest(post("""
                {"code": " ", "type": "STANDARD", "storeId": 1}
                """));
    }

    /**
     * The code is part of the scooter's URL and of its MQTT topic, so it is limited to letters,
     * digits and hyphens, 1 to 32 characters (assumption of HE-29: the specification sets no format).
     */
    @ParameterizedTest
    @Requirement("HE-29")
    @ValueSource(strings = {"AV/01", "AV 01", "AV#1", "AV-01 ", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAA-01"})
    void whenCodeHasAnInvalidFormat_thenBadRequest(String code) {
        assertBadRequest(post("""
                {"code": "%s", "type": "STANDARD", "storeId": 1}
                """.formatted(code)));
    }

    @Test
    @Requirement("HE-29")
    void whenCodeHasTheMaximumLength_thenItIsAccepted() {
        String code = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAA-01";
        given(registerScooter.register(any()))
                .willReturn(new Scooter(code, ScooterType.STANDARD, ScooterState.INACTIVE, 1L));

        MvcTestResult result = post("""
                {"code": "%s", "type": "STANDARD", "storeId": 1}
                """.formatted(code));

        assertThat(result).hasStatus(HttpStatus.CREATED);
    }

    @Test
    @Requirement("HE-29")
    void whenTypeIsMissing_thenBadRequest() {
        assertBadRequest(post("""
                {"code": "AV-01", "storeId": 1}
                """));
    }

    @Test
    @Requirement("HE-29")
    void whenTypeIsUnknown_thenBadRequest() {
        assertBadRequest(post("""
                {"code": "AV-01", "type": "BICYCLE", "storeId": 1}
                """));
    }

    @Test
    @Requirement("HE-29")
    void whenStoreIsMissing_thenBadRequest() {
        assertBadRequest(post("""
                {"code": "AV-01", "type": "STANDARD"}
                """));
    }

    @Test
    @Requirement("HE-29")
    void whenScooterExists_thenItIsReturned() {
        given(scooterQuery.findByCode("AV-01"))
                .willReturn(Optional.of(new Scooter("AV-01", ScooterType.STANDARD, ScooterState.INACTIVE, 1L)));

        MvcTestResult result = mvc.get()
                .uri("/api/v1/scooters/AV-01")
                .with(loggedInAs("COURIER"))
                .exchange();

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"code": "AV-01", "type": "STANDARD", "state": "INACTIVE", "storeId": 1}
                """);
    }

    @Test
    @Requirement("HE-29")
    void whenScooterDoesNotExist_thenNotFound() {
        given(scooterQuery.findByCode("XX-99")).willReturn(Optional.empty());

        MvcTestResult result = mvc.get()
                .uri("/api/v1/scooters/XX-99")
                .with(loggedInAs("COURIER"))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo("Scooter not found");
        then(scooterQuery).should().findByCode("XX-99");
    }

    /** The courier of the requests below; the backend reads the courier's store from the account. */
    private static final String RITA = "rita@example.test";

    /**
     * A courier's request, authenticated as in the application ({@code AccountRolesConverter}): the
     * name of the authentication is the account's email, normalized, while {@code sub} is Keycloak's
     * own user id, which the platform never uses. The claim is not normalized (it differs in case
     * from the name), so a controller that uses {@code sub} or the raw claim fails; reading the name,
     * or the claim through {@code TokenClaims.email}, passes.
     */
    private static RequestPostProcessor courier() {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("0b6f6f0e-6c1d-4a51-9d55-2f0d3c1a7e10")
                .claim("email", "Rita@Example.TEST")
                .build();
        return authentication(
                new JwtAuthenticationToken(token, List.of(new SimpleGrantedAuthority("ROLE_COURIER")), RITA));
    }

    private MvcTestResult getAvailable(String query) {
        return getAvailable(query, courier());
    }

    private MvcTestResult getAvailable(String query, RequestPostProcessor user) {
        return mvc.get().uri("/api/v1/scooters?" + query).with(user).exchange();
    }

    @Test
    @Requirement("HE-31")
    void whenNoTokenIsSent_thenUnauthorizedAndNoScooterIsListed() {
        MvcTestResult result =
                mvc.get().uri("/api/v1/scooters?available=true&orderId=4").exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        then(availableScooters).shouldHaveNoInteractions();
    }

    /** Choosing a scooter for a delivery is what a courier does. */
    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-31")
    void whenUserIsNotACourier_thenForbiddenAndNoScooterIsListed(String role) {
        MvcTestResult result = getAvailable("available=true&orderId=4", loggedInAs(role));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(availableScooters).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-31")
    void whenCourierAsksForAvailableScooters_thenEachShowsItsTypeAndBattery() {
        given(availableScooters.availableForOrder(RITA, 3L))
                .willReturn(List.of(
                        new AvailableScooter("AV-01", ScooterType.STANDARD, 80),
                        new AvailableScooter("AV-LR", ScooterType.LONG_RANGE, 60)));

        MvcTestResult result = getAvailable("available=true&orderId=3");

        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                [{"code": "AV-01", "type": "STANDARD", "batteryPercent": 80},
                 {"code": "AV-LR", "type": "LONG_RANGE", "batteryPercent": 60}]
                """);
    }

    /**
     * The store is the courier's own (HE-35). A {@code storeId} sent next to the filter is ignored on
     * purpose, not refused: the request still asks for the courier's own available scooters.
     */
    @Test
    @Requirement("HE-31")
    void whenCourierSendsAStore_thenTheScootersOfTheCouriersOwnStoreAreListed() {
        given(availableScooters.availableForOrder(RITA, 4L))
                .willReturn(List.of(new AvailableScooter("AV-01", ScooterType.STANDARD, 80)));

        MvcTestResult result = getAvailable("available=true&orderId=4&storeId=2");

        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                [{"code": "AV-01", "type": "STANDARD", "batteryPercent": 80}]
                """);
    }

    @Test
    @Requirement("HE-31")
    void whenNoScooterIsAvailable_thenEmptyList() {
        given(availableScooters.availableForOrder(RITA, 4L)).willReturn(List.of());

        assertThat(getAvailable("available=true&orderId=4"))
                .hasStatusOk()
                .bodyJson()
                .isStrictlyEqualTo("[]");
        then(availableScooters).should().availableForOrder(RITA, 4L);
    }

    @Test
    @Requirement("HE-215")
    void whenTheOrderDoesNotExist_thenNotFound() {
        given(availableScooters.availableForOrder(RITA, 9L)).willThrow(new OrderNotFoundException(9));

        assertThat(getAvailable("available=true&orderId=9")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    @Requirement("HE-215")
    void whenTheOrderIsOfAnotherStore_thenUnprocessable() {
        given(availableScooters.availableForOrder(RITA, 9L)).willThrow(new OrderOfAnotherStoreException(9));

        assertThat(getAvailable("available=true&orderId=9")).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @ParameterizedTest
    @Requirement("HE-31")
    @ValueSource(
            strings = {
                "available=true",
                "available=true&orderId=first",
                "available=true&orderId=0",
                "available=true&orderId=-1"
            })
    void whenTheOrderIsMissingOrInvalid_thenBadRequest(String query) {
        MvcTestResult result = getAvailable(query);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(availableScooters).should(never()).availableForOrder(any(), anyLong());
    }

    /**
     * Each role lists scooters only through its own filter (HE-61 and HE-63 add theirs); without
     * "available=true" this list is not what the courier asked for.
     */
    @ParameterizedTest
    @Requirement("HE-31")
    @ValueSource(strings = {"orderId=4", "available=false&orderId=4"})
    void whenTheAvailableFilterIsMissing_thenBadRequestAndNoScooterIsListed(String query) {
        MvcTestResult result = getAvailable(query);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(availableScooters).shouldHaveNoInteractions();
    }

    private MvcTestResult patch(String code, String json) {
        return patch(code, json, loggedInAs("OPERATOR"));
    }

    private MvcTestResult patch(String code, String json, JwtRequestPostProcessor user) {
        return mvc.patch()
                .uri("/api/v1/scooters/{code}", code)
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .exchange();
    }

    /** A state change that is not allowed here is answered with a ProblemDetail and changes nothing. */
    private void assertStateChangeBadRequest(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(changeScooterState).should(never()).activate(any());
        then(changeScooterState).should(never()).deactivate(any());
        then(retireScooter).should(never()).retire(any());
    }

    @Test
    @Requirement("HE-30")
    void whenOperatorSetsTheStateToAvailable_thenTheScooterIsActivated() {
        given(changeScooterState.activate("AV-01"))
                .willReturn(new Scooter("AV-01", ScooterType.STANDARD, ScooterState.AVAILABLE, 1L));

        MvcTestResult result = patch("AV-01", """
                {"state": "AVAILABLE"}
                """);

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"code": "AV-01", "type": "STANDARD", "state": "AVAILABLE", "storeId": 1}
                """);
        then(changeScooterState).should().activate("AV-01");
    }

    @Test
    @Requirement("HE-30")
    void whenOperatorSetsTheStateToInactive_thenTheScooterIsDeactivated() {
        given(changeScooterState.deactivate("AV-01"))
                .willReturn(new Scooter("AV-01", ScooterType.STANDARD, ScooterState.INACTIVE, 1L));

        MvcTestResult result = patch("AV-01", """
                {"state": "INACTIVE"}
                """);

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"code": "AV-01", "type": "STANDARD", "state": "INACTIVE", "storeId": 1}
                """);
        then(changeScooterState).should().deactivate("AV-01");
    }

    @Test
    @Requirement("HE-30")
    void whenStateChangeIsRefused_thenConflict() {
        given(changeScooterState.deactivate("AV-01"))
                .willThrow(new ScooterStateChangeRefusedException("AV-01", ScooterState.IN_USE, ScooterState.INACTIVE));

        MvcTestResult result = patch("AV-01", """
                {"state": "INACTIVE"}
                """);

        assertThat(result).hasStatus(HttpStatus.CONFLICT).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.detail")
                .isEqualTo("Scooter AV-01 cannot go from IN_USE to INACTIVE");
    }

    /** Another change holds the scooter's lock for longer than the lock timeout. */
    @Test
    @Requirement("HE-30")
    void whenScooterToDeactivateIsLockedByAnotherChange_thenConflict() {
        given(changeScooterState.deactivate("AV-01")).willThrow(new CannotAcquireLockException("lock timeout"));

        MvcTestResult result = patch("AV-01", """
                {"state": "INACTIVE"}
                """);

        assertThat(result).hasStatus(HttpStatus.CONFLICT).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-30")
    void whenScooterToChangeDoesNotExist_thenNotFound() {
        given(changeScooterState.activate("XX-99")).willThrow(new ScooterNotFoundException("XX-99"));

        MvcTestResult result = patch("XX-99", """
                {"state": "AVAILABLE"}
                """);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement({"HE-30", "HE-37"})
    void whenStateIsMissing_thenBadRequest() {
        assertStateChangeBadRequest(patch("AV-01", "{}"));
    }

    @Test
    @Requirement({"HE-30", "HE-37"})
    void whenStateIsUnknown_thenBadRequest() {
        assertStateChangeBadRequest(patch("AV-01", """
                {"state": "BROKEN"}
                """));
    }

    /** Reserved, in use and maintenance are reached through bookings and maintenance. */
    @ParameterizedTest
    @ValueSource(strings = {"RESERVED", "IN_USE", "MAINTENANCE"})
    @Requirement({"HE-30", "HE-37"})
    void whenOperatorSetsAStateOtherThanAvailableInactiveOrRetired_thenBadRequest(String state) {
        assertStateChangeBadRequest(patch("AV-01", """
                {"state": "%s"}
                """.formatted(state)));
    }

    @Test
    @Requirement("HE-37")
    void whenOperatorSetsTheStateToRetired_thenTheScooterIsRetired() {
        given(retireScooter.retire("AV-01"))
                .willReturn(new Scooter("AV-01", ScooterType.STANDARD, ScooterState.RETIRED, 1L));

        MvcTestResult result = patch("AV-01", """
                {"state": "RETIRED"}
                """);

        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {"code": "AV-01", "type": "STANDARD", "state": "RETIRED", "storeId": 1}
                """);
        then(retireScooter).should().retire("AV-01");
    }

    @Test
    @Requirement("HE-37")
    void whenRetirementIsRefused_thenConflict() {
        given(retireScooter.retire("AV-01"))
                .willThrow(
                        new ScooterStateChangeRefusedException("AV-01", ScooterState.AVAILABLE, ScooterState.RETIRED));

        MvcTestResult result = patch("AV-01", """
                {"state": "RETIRED"}
                """);

        assertThat(result).hasStatus(HttpStatus.CONFLICT).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result)
                .bodyJson()
                .extractingPath("$.detail")
                .isEqualTo("Scooter AV-01 cannot go from AVAILABLE to RETIRED");
    }

    @Test
    @Requirement("HE-37")
    void whenScooterToRetireDoesNotExist_thenNotFound() {
        given(retireScooter.retire("XX-99")).willThrow(new ScooterNotFoundException("XX-99"));

        MvcTestResult result = patch("XX-99", """
                {"state": "RETIRED"}
                """);

        assertThat(result).hasStatus(HttpStatus.NOT_FOUND).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    /** RESERVED is reached through bookings, never set by the operator. */
    @Test
    @Requirement("HE-37")
    void whenOperatorSetsAStateReachedThroughBookings_thenBadRequestAndNothingIsRetired() {
        MvcTestResult result = patch("AV-01", """
                {"state": "RESERVED"}
                """);

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(retireScooter).should(never()).retire(any());
    }

    /** Another change holds the scooter's lock for longer than the lock timeout. */
    @Test
    @Requirement("HE-37")
    void whenScooterIsLockedByAnotherChange_thenConflict() {
        given(retireScooter.retire("AV-01")).willThrow(new CannotAcquireLockException("lock timeout"));

        MvcTestResult result = patch("AV-01", """
                {"state": "RETIRED"}
                """);

        assertThat(result).hasStatus(HttpStatus.CONFLICT).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-29")
    void whenNoTokenIsSent_thenUnauthorizedAndNothingIsRegistered() {
        MvcTestResult result = mvc.post()
                .uri("/api/v1/scooters")
                .contentType(MediaType.APPLICATION_JSON)
                .content(REGISTER_AV01)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        then(registerScooter).should(never()).register(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-29")
    void whenUserIsNotAnOperator_thenForbiddenAndNothingIsRegistered(String role) {
        MvcTestResult result = post(REGISTER_AV01, loggedInAs(role));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(registerScooter).should(never()).register(any());
    }

    @Test
    @Requirement("HE-30")
    void whenNoTokenIsSent_thenUnauthorizedAndTheStateDoesNotChange() {
        MvcTestResult result = mvc.patch()
                .uri("/api/v1/scooters/AV-01")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"state": "INACTIVE"}
                        """)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        then(changeScooterState).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-37")
    void whenNoTokenIsSent_thenUnauthorizedAndNothingIsRetired() {
        MvcTestResult result = mvc.patch()
                .uri("/api/v1/scooters/AV-01")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"state": "RETIRED"}
                        """)
                .exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        then(retireScooter).should(never()).retire(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-30")
    void whenUserIsNotAnOperator_thenForbiddenAndTheStateDoesNotChange(String role) {
        MvcTestResult result = patch("AV-01", """
                {"state": "INACTIVE"}
                """, loggedInAs(role));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(changeScooterState).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-37")
    void whenUserIsNotAnOperator_thenForbiddenAndNothingIsRetired(String role) {
        MvcTestResult result = patch("AV-01", """
                {"state": "RETIRED"}
                """, loggedInAs(role));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(retireScooter).should(never()).retire(any());
    }

    private MvcTestResult getUnlockPending(JwtRequestPostProcessor user) {
        return mvc.get().uri("/api/v1/scooters?unlockPending=true").with(user).exchange();
    }

    @Test
    @Requirement("HE-63")
    @DisplayName(
            "BR12: each scooter with an unacknowledged unlock command shows its store and when the command was first sent")
    void whenTheOperatorAsksForTheUnlocksPending_thenEachShowsItsScooterStoreAndFirstSend() {
        given(unacknowledgedUnlocks.unacknowledgedUnlocks())
                .willReturn(List.of(
                        new UnacknowledgedUnlock("AV-01", 1L, "Aveiro", Instant.parse("2026-12-14T12:00:00Z"))));

        MvcTestResult result = getUnlockPending(loggedInAs("OPERATOR"));

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().isLenientlyEqualTo("""
                        [{"scooterCode": "AV-01", "storeId": 1, "storeName": "Aveiro",
                          "firstSentAt": "2026-12-14T12:00:00Z"}]
                        """);
    }

    @Test
    @Requirement("HE-63")
    void whenATechnicianAsksForTheUnlocksPending_thenTheListIsAnswered() {
        given(unacknowledgedUnlocks.unacknowledgedUnlocks())
                .willReturn(List.of(
                        new UnacknowledgedUnlock("IL-02", 2L, "Ílhavo", Instant.parse("2026-12-14T12:00:00Z"))));

        MvcTestResult result = getUnlockPending(loggedInAs("TECHNICIAN"));

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[0].scooterCode").isEqualTo("IL-02");
    }

    @Test
    @Requirement("HE-63")
    void whenTheUnlockPendingFilterIsFalse_thenTheListIsNotAnswered() {
        MvcTestResult result = mvc.get()
                .uri("/api/v1/scooters?unlockPending=false")
                .with(loggedInAs("OPERATOR"))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        then(unacknowledgedUnlocks).should(never()).unacknowledgedUnlocks();
    }

    /**
     * Exactly one filter selects the listing: with both, neither listing answers, whoever asks (a
     * request that matches two listings must not end in a 500).
     */
    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN", "COURIER"})
    @Requirement("HE-63")
    void whenBothListingFiltersAreSent_thenBadRequestAndNoScooterIsListed(String role) {
        MvcTestResult result = mvc.get()
                .uri("/api/v1/scooters?available=true&unlockPending=true&orderId=4")
                .with(loggedInAs(role))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
        then(unacknowledgedUnlocks).shouldHaveNoInteractions();
        then(availableScooters).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-63")
    void whenAnotherRoleAsksForTheUnlocksPending_thenItIsForbidden(String role) {
        MvcTestResult result = getUnlockPending(loggedInAs(role));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(unacknowledgedUnlocks).should(never()).unacknowledgedUnlocks();
    }

    @Test
    @Requirement("HE-63")
    void whenNobodyIsLoggedIn_thenTheUnlocksPendingAreNotAnswered() {
        assertThat(mvc.get().uri("/api/v1/scooters?unlockPending=true").exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }
}
