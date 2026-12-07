package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.List;
import java.util.Map;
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
import pt.ua.hipereats.application.port.in.FleetScooter;
import pt.ua.hipereats.application.port.in.FleetStateQuery;
import pt.ua.hipereats.application.port.in.StoreFleetState;
import pt.ua.hipereats.application.port.in.StoreQuery;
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
}
