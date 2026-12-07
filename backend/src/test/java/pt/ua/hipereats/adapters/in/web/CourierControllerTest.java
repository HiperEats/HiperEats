package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pt.ua.hipereats.application.port.in.CourierShift;
import pt.ua.hipereats.application.port.in.CourierShiftQuery;
import pt.ua.hipereats.application.port.in.TodayShifts;
import pt.ua.hipereats.domain.shift.ShiftStatus;

@WebMvcTest(CourierController.class)
@Import(SecurityConfiguration.class)
class CourierControllerTest {

    private static final String RITA = "rita@example.test";
    private static final String MY_SHIFT = "/api/v1/couriers/me/shift";

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private CourierShiftQuery shifts;

    /**
     * A courier's request, authenticated as in the application ({@code AccountRolesConverter}): the
     * name of the authentication is the account's email; {@code sub} is Keycloak's own user id.
     */
    private static RequestPostProcessor courier() {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("0b6f6f0e-6c1d-4a51-9d55-2f0d3c1a7e10")
                .claim("email", RITA)
                .build();
        return authentication(
                new JwtAuthenticationToken(token, List.of(new SimpleGrantedAuthority("ROLE_COURIER")), RITA));
    }

    private static RequestPostProcessor loggedInAs(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    @Requirement("HE-214")
    void whenCourierHasShiftsToday_thenEachShowsItsStartEndAndStatusWithTheLisbonOffset() {
        given(shifts.todayFor(RITA))
                .willReturn(new TodayShifts(
                        LocalDate.of(2026, 7, 15),
                        true,
                        List.of(
                                new CourierShift(
                                        OffsetDateTime.parse("2026-07-15T11:00:00+01:00"),
                                        OffsetDateTime.parse("2026-07-15T15:00:00+01:00"),
                                        ShiftStatus.CURRENT),
                                new CourierShift(
                                        OffsetDateTime.parse("2026-07-15T18:00:00+01:00"),
                                        OffsetDateTime.parse("2026-07-15T22:00:00+01:00"),
                                        ShiftStatus.UPCOMING))));

        MvcTestResult result = mvc.get().uri(MY_SHIFT).with(courier()).exchange();

        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"date": "2026-07-15",
                 "onShift": true,
                 "shifts": [{"startsAt": "2026-07-15T11:00:00+01:00", "endsAt": "2026-07-15T15:00:00+01:00",
                             "status": "CURRENT"},
                            {"startsAt": "2026-07-15T18:00:00+01:00", "endsAt": "2026-07-15T22:00:00+01:00",
                             "status": "UPCOMING"}]}
                """);
    }

    @Test
    @Requirement("HE-214")
    void whenCourierHasNoShiftToday_thenOkWithNoShift() {
        given(shifts.todayFor(RITA)).willReturn(new TodayShifts(LocalDate.of(2026, 12, 3), false, List.of()));

        MvcTestResult result = mvc.get().uri(MY_SHIFT).with(courier()).exchange();

        assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {"date": "2026-12-03", "onShift": false, "shifts": []}
                """);
        then(shifts).should().todayFor(RITA);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    @Requirement("HE-214")
    void whenUserIsNotACourier_thenForbiddenAndNoShiftIsRead(String role) {
        MvcTestResult result = mvc.get().uri(MY_SHIFT).with(loggedInAs(role)).exchange();

        assertThat(result).as(role).hasStatus(HttpStatus.FORBIDDEN);
        then(shifts).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-214")
    void whenNoTokenIsSent_thenUnauthorizedAndNoShiftIsRead() {
        MvcTestResult result = mvc.get().uri(MY_SHIFT).exchange();

        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        then(shifts).shouldHaveNoInteractions();
    }

    /** Shifts are loaded as data: no endpoint creates or changes them (shift planning is out of scope). */
    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    @Requirement("HE-214")
    void whenACourierTriesToChangeTheShift_thenMethodNotAllowed(String method) {
        MvcTestResult result = mvc.perform(MockMvcRequestBuilders.request(HttpMethod.valueOf(method), MY_SHIFT)
                .with(courier()));

        assertThat(result).as(method).hasStatus(HttpStatus.METHOD_NOT_ALLOWED);
        then(shifts).shouldHaveNoInteractions();
    }
}
