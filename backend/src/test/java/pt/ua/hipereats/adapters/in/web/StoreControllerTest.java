package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import pt.ua.hipereats.application.StoreNameAlreadyUsedException;
import pt.ua.hipereats.application.port.in.AccountStatusQuery;
import pt.ua.hipereats.application.port.in.FleetScooter;
import pt.ua.hipereats.application.port.in.FleetStateQuery;
import pt.ua.hipereats.application.port.in.RegisterStoreUseCase;
import pt.ua.hipereats.application.port.in.StoreDetailsQuery;
import pt.ua.hipereats.application.port.in.StoreFleetState;
import pt.ua.hipereats.application.port.in.StoreQuery;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.NewStore;
import pt.ua.hipereats.domain.fleet.RegisteredStore;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;
import pt.ua.hipereats.domain.fleet.StoreSummary;

/**
 * The stores of the platform, for the forms of the admin (HE-267: the store of a new account) and
 * the operator (registering scooters), and the fleet state of each store for the operator dashboard
 * (HE-61).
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

    @MockitoBean
    private FleetStateQuery fleetState;

    @MockitoBean
    private RegisterStoreUseCase registerStore;

    @MockitoBean
    private StoreDetailsQuery storeDetails;

    private static JwtRequestPostProcessor userWith(String role) {
        return jwt().jwt(token -> token.claim("email", "user@example.test"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "OPERATOR"})
    @Requirement("HE-35")
    void whenAnAdminOrOperatorAsksForTheStores_thenEachOneIsListedWithItsIdAndName(String role) {
        given(stores.listStores()).willReturn(List.of(new StoreSummary(1L, "Aveiro"), new StoreSummary(2L, "Ílhavo")));

        assertThat(mvc.get().uri("/api/v1/stores").with(userWith(role)).exchange())
                .hasStatusOk()
                .bodyJson()
                .isStrictlyEqualTo("""
                        [{"id": 1, "name": "Aveiro"}, {"id": 2, "name": "Ílhavo"}]
                        """);
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "TECHNICIAN", "CHAIN_MANAGER"})
    @Requirement("HE-35")
    void whenAnotherRoleAsksForTheStores_thenItIsForbidden(String role) {
        assertThat(mvc.get().uri("/api/v1/stores").with(userWith(role)).exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        then(stores).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-35")
    void whenNoTokenIsSent_thenTheStoresAreNotListed() {
        assertThat(mvc.get().uri("/api/v1/stores").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
        then(stores).shouldHaveNoInteractions();
    }

    // Fleet state of each store (HE-61)

    private static final String FLEET_STATE = "/api/v1/stores/fleet-state";

    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN"})
    @Requirement("HE-61")
    void whenAnOperatorOrTechnicianAsksForTheFleetState_thenEachStoreIsShownWithItsCountsAndLists(String role) {
        given(fleetState.fleetState())
                .willReturn(List.of(new StoreFleetState(
                        1L,
                        "Aveiro",
                        Map.of(
                                ScooterState.INACTIVE,
                                0,
                                ScooterState.AVAILABLE,
                                2,
                                ScooterState.RESERVED,
                                0,
                                ScooterState.IN_USE,
                                1,
                                ScooterState.MAINTENANCE,
                                1),
                        List.of(new FleetScooter("AV-04", ScooterType.STANDARD, ScooterState.MAINTENANCE, null)),
                        List.of(new FleetScooter("AV-02", ScooterType.LONG_RANGE, ScooterState.AVAILABLE, 12)))));

        assertThat(mvc.get().uri(FLEET_STATE).with(userWith(role)).exchange())
                .hasStatusOk()
                .bodyJson()
                .isStrictlyEqualTo("""
                        [{
                          "storeId": 1,
                          "storeName": "Aveiro",
                          "scootersByState": {"INACTIVE": 0, "AVAILABLE": 2, "RESERVED": 0, "IN_USE": 1,
                                              "MAINTENANCE": 1},
                          "inMaintenance": [{"code": "AV-04", "type": "STANDARD", "state": "MAINTENANCE",
                                             "batteryPercent": null}],
                          "lowBattery": [{"code": "AV-02", "type": "LONG_RANGE", "state": "AVAILABLE",
                                          "batteryPercent": 12}]
                        }]
                        """);
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-61")
    void whenAnotherRoleAsksForTheFleetState_thenItIsForbidden(String role) {
        assertThat(mvc.get().uri(FLEET_STATE).with(userWith(role)).exchange()).hasStatus(HttpStatus.FORBIDDEN);
        then(fleetState).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-61")
    void whenNoTokenIsSent_thenTheFleetStateIsNotShown() {
        assertThat(mvc.get().uri(FLEET_STATE).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
        then(fleetState).shouldHaveNoInteractions();
    }

    // HE-859: the operator registers a store.

    private static final String VALID = """
            {"name": "Aveiro Glicínias", "address": "Rua Direita 10, Aveiro", "latitude": 40.6405,
             "longitude": -8.6538, "fleetCapacity": 12}
            """;

    private static RegisteredStore glicinias() {
        return new RegisteredStore(
                7L, "Aveiro Glicínias", "Rua Direita 10, Aveiro", new GeoPosition(40.6405, -8.6538), 12);
    }

    private MvcTestResult post(String body, JwtRequestPostProcessor user) {
        return mvc.post()
                .uri("/api/v1/stores")
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    @Test
    @Requirement("HE-859")
    void whenTheOperatorRegistersAStore_then201WithItsLocationAndTheStore() {
        given(registerStore.register(new NewStore(
                        "Aveiro Glicínias", "Rua Direita 10, Aveiro", new GeoPosition(40.6405, -8.6538), 12)))
                .willReturn(glicinias());

        MvcTestResult result = post(VALID, userWith("OPERATOR"));

        assertThat(result).hasStatus(HttpStatus.CREATED).headers().hasValue("Location", "/api/v1/stores/7");
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"id": 7, "name": "Aveiro Glicínias", "address": "Rua Direita 10, Aveiro",
                 "latitude": 40.6405, "longitude": -8.6538, "fleetCapacity": 12}
                """);
    }

    @ParameterizedTest
    @Requirement("HE-859")
    @ValueSource(
            strings = {
                "{\"address\": \"Rua Direita 10\", \"latitude\": 40.6, \"longitude\": -8.6, \"fleetCapacity\": 12}",
                "{\"name\": \" \", \"address\": \"Rua Direita 10\", \"latitude\": 40.6, \"longitude\": -8.6, \"fleetCapacity\": 12}",
                "{\"name\": \"Aveiro\", \"latitude\": 40.6, \"longitude\": -8.6, \"fleetCapacity\": 12}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"longitude\": -8.6, \"fleetCapacity\": 12}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"latitude\": 40.6, \"fleetCapacity\": 12}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"latitude\": 40.6, \"longitude\": -8.6}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"latitude\": 91, \"longitude\": -8.6, \"fleetCapacity\": 12}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"latitude\": 40.6, \"longitude\": -181, \"fleetCapacity\": 12}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"latitude\": \"north\", \"longitude\": -8.6, \"fleetCapacity\": 12}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"latitude\": 40.6, \"longitude\": -8.6, \"fleetCapacity\": \"twelve\"}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"latitude\": 40.6, \"longitude\": -8.6, \"fleetCapacity\": 1.5}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"latitude\": 40.6, \"longitude\": -8.6, \"fleetCapacity\": 3000000000}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"latitude\": \"NaN\", \"longitude\": -8.6, \"fleetCapacity\": 12}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua Direita 10\", \"latitude\": 40.6, \"longitude\": \"NaN\", \"fleetCapacity\": 12}",
                "{\"name\": \"Ave\\u0000iro\", \"address\": \"Rua Direita 10\", \"latitude\": 40.6, \"longitude\": -8.6, \"fleetCapacity\": 12}",
                "{\"name\": \"Aveiro\", \"address\": \"Rua\\u0000Direita 10\", \"latitude\": 40.6, \"longitude\": -8.6, \"fleetCapacity\": 12}",
                "not json",
                "{}"
            })
    void whenAFieldIsMissingOrInvalid_then400AndNothingIsRegistered(String body) {
        MvcTestResult result = post(body, userWith("OPERATOR"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        then(registerStore).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-859")
    @DisplayName("BR13: a fleet capacity written as a string of digits is read as the number, like in every endpoint")
    void whenTheFleetCapacityIsAStringOfDigits_thenItIsReadAsTheNumber() {
        given(registerStore.register(argThat(store -> store.fleetCapacity() == 12)))
                .willReturn(glicinias());

        assertThat(post(VALID.replace("\"fleetCapacity\": 12", "\"fleetCapacity\": \"12\""), userWith("OPERATOR")))
                .hasStatus(HttpStatus.CREATED);
    }

    @ParameterizedTest
    @Requirement("HE-859")
    @ValueSource(ints = {0, -1})
    @DisplayName("BR13: a fleet capacity below 1 is refused with 400")
    void whenTheFleetCapacityIsBelowOne_then400(int capacity) {
        String body = VALID.replace("\"fleetCapacity\": 12", "\"fleetCapacity\": " + capacity);

        assertThat(post(body, userWith("OPERATOR"))).hasStatus(HttpStatus.BAD_REQUEST);
        then(registerStore).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-859")
    @DisplayName("BR13: a fleet capacity of 1 is accepted")
    void whenTheFleetCapacityIsOne_thenTheStoreIsRegistered() {
        given(registerStore.register(argThat(store -> store.fleetCapacity() == 1)))
                .willReturn(glicinias());

        assertThat(post(VALID.replace("\"fleetCapacity\": 12", "\"fleetCapacity\": 1"), userWith("OPERATOR")))
                .hasStatus(HttpStatus.CREATED);
    }

    @ParameterizedTest
    @Requirement("HE-859")
    @CsvSource({"90, 180", "-90, -180"})
    void whenTheLocationIsOnTheEdgeOfTheValidRange_thenTheStoreIsRegisteredThere(double latitude, double longitude) {
        given(registerStore.register(argThat(store -> store.position().equals(new GeoPosition(latitude, longitude)))))
                .willReturn(glicinias());
        String body = VALID.replace("\"latitude\": 40.6405", "\"latitude\": " + latitude)
                .replace("\"longitude\": -8.6538", "\"longitude\": " + longitude);

        assertThat(post(body, userWith("OPERATOR"))).hasStatus(HttpStatus.CREATED);
    }

    @Test
    @Requirement("HE-859")
    void whenTheNameIsAlreadyUsed_then409() {
        given(registerStore.register(any())).willThrow(new StoreNameAlreadyUsedException("Aveiro Glicínias"));

        MvcTestResult result = post(VALID, userWith("OPERATOR"));

        assertThat(result).hasStatus(HttpStatus.CONFLICT).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-859")
    void whenAnotherRoleRegistersAStore_thenItIsForbiddenAndNothingIsRegistered(String role) {
        assertThat(post(VALID, userWith(role))).hasStatus(HttpStatus.FORBIDDEN);
        then(registerStore).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-859")
    void whenNoTokenIsSent_thenNoStoreIsRegistered() {
        assertThat(mvc.post()
                        .uri("/api/v1/stores")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID)
                        .exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);
        then(registerStore).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "ADMIN"})
    @Requirement("HE-859")
    void whenTheStoreExists_thenItIsFoundByItsId(String role) {
        given(storeDetails.findStore(7L)).willReturn(Optional.of(glicinias()));

        assertThat(mvc.get().uri("/api/v1/stores/7").with(userWith(role)).exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.name")
                .isEqualTo("Aveiro Glicínias");
    }

    @ParameterizedTest
    @ValueSource(strings = {"COURIER", "TECHNICIAN", "CHAIN_MANAGER"})
    @Requirement("HE-859")
    void whenAnotherRoleAsksForAStore_thenItIsForbidden(String role) {
        assertThat(mvc.get().uri("/api/v1/stores/7").with(userWith(role)).exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
        then(storeDetails).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-859")
    void whenTheStoreDoesNotExist_thenItIsNotFound() {
        given(storeDetails.findStore(404L)).willReturn(Optional.empty());

        assertThat(mvc.get()
                        .uri("/api/v1/stores/404")
                        .with(userWith("OPERATOR"))
                        .exchange())
                .hasStatus(HttpStatus.NOT_FOUND);
    }
}
