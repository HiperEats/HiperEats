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
import java.math.BigDecimal;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pt.ua.hipereats.application.BookingOfAnotherCourierException;
import pt.ua.hipereats.application.NoActiveUseException;
import pt.ua.hipereats.application.UseNotInProgressException;
import pt.ua.hipereats.application.port.in.ActiveBookingQuery;
import pt.ua.hipereats.application.port.in.EndUseUseCase;
import pt.ua.hipereats.application.port.in.ReportProblemUseCase;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingRefusedException;
import pt.ua.hipereats.domain.booking.BookingStatus;

/** PATCH /api/v1/bookings/{id}: a courier ends their use; GET ?active=true: their active booking (HE-34). */
@WebMvcTest(EndUseController.class)
@Import(SecurityConfiguration.class)
class EndUseControllerTest {

    private static final String RITA = "rita@example.test";
    private static final String USE = "/api/v1/bookings/7";
    private static final String END = "{\"status\": \"ENDED\"}";
    private static final Instant STARTED = Instant.parse("2026-12-09T19:00:00Z");
    private static final Instant ENDED = Instant.parse("2026-12-09T19:40:00Z");

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private EndUseUseCase endUse;

    @MockitoBean
    private ActiveBookingQuery activeBookings;

    @MockitoBean
    private ReportProblemUseCase reportProblem;

    private static RequestPostProcessor courier() {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("email", RITA)
                .build();
        return authentication(
                new JwtAuthenticationToken(token, List.of(new SimpleGrantedAuthority("ROLE_COURIER")), RITA));
    }

    private static Booking inUse() {
        return new Booking(
                7L, 1L, "AV-01", BookingStatus.IN_USE, "Rua Direita 10, Aveiro", BigDecimal.ONE, 9L, null, STARTED);
    }

    private MvcTestResult patch(String body, RequestPostProcessor user) {
        return mvc.patch()
                .uri(USE)
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR7: the ended use shows the overtime charged to the chain")
    void whenCourierEndsTheirUse_then200WithTheEndedUseAndItsOvertimeChargedToTheChain() {
        given(endUse.end(RITA, 7L)).willReturn(inUse().end(ENDED, new BigDecimal("2.00")));

        MvcTestResult result = patch(END, courier());

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"id": 7, "scooterCode": "AV-01", "status": "ENDED",
                 "startedAt": "2026-12-09T19:00:00Z", "endedAt": "2026-12-09T19:40:00Z",
                 "overtimeCharge": {"amount": 2.00, "currency": "EUR", "chargedTo": "CHAIN"}}
                """);
    }

    @ParameterizedTest
    @Requirement("HE-34")
    @ValueSource(strings = {"{}", "{\"status\": \"IN_USE\"}", "{\"status\": \"RESERVED\"}", "{\"status\": \"ended\"}"})
    void whenTheBodyDoesNotEndTheUse_then400(String body) {
        assertThat(patch(body, courier())).hasStatus(HttpStatus.BAD_REQUEST);
        then(endUse).should(never()).end(any(), anyLong());
    }

    @Test
    @Requirement("HE-34")
    @DisplayName("BR12: a scooter not locked within the parking area of its store refuses the end with 422")
    void whenABusinessRuleRefusesTheEnd_then422NamingTheRule() {
        given(endUse.end(RITA, 7L)).willThrow(new BookingRefusedException("BR12", "Scooter AV-01 is not locked"));

        MvcTestResult result = patch(END, courier());

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(result).bodyJson().extractingPath("$.rule").isEqualTo("BR12");
    }

    @Test
    @Requirement("HE-34")
    void whenTheUseIsAnotherCouriers_then403() {
        given(endUse.end(RITA, 7L)).willThrow(new BookingOfAnotherCourierException(7L));

        assertThat(patch(END, courier())).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    @Requirement("HE-34")
    void whenTheCourierHasNoSuchUseInProgress_then404() {
        given(endUse.end(RITA, 7L)).willThrow(new NoActiveUseException(7L));

        assertThat(patch(END, courier())).hasStatus(HttpStatus.NOT_FOUND);
    }

    @ParameterizedTest
    @Requirement("HE-34")
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    void whenUserIsNotACourier_then403(String role) {
        assertThat(patch(END, jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role))))
                .hasStatus(HttpStatus.FORBIDDEN);
        then(endUse).should(never()).end(any(), anyLong());
    }

    @Test
    @Requirement("HE-34")
    void whenNoToken_then401() {
        assertThat(mvc.patch()
                        .uri(USE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(END)
                        .exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    // HE-201: the courier reports a problem with the scooter of their use, an update of the booking.

    private static final String REPORT = "{\"problem\": \"The brakes are loose\"}";

    @Test
    @Requirement("HE-201")
    @DisplayName("BR8: a problem reported by the courier is kept on the use, which goes on")
    void whenCourierReportsAProblem_then200WithTheUseAndTheProblem() {
        given(reportProblem.report(RITA, 7L, "The brakes are loose"))
                .willReturn(inUse().reportProblem("The brakes are loose"));

        MvcTestResult result = patch(REPORT, courier());

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("IN_USE");
        assertThat(result).bodyJson().extractingPath("$.problem").isEqualTo("The brakes are loose");
        then(endUse).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @Requirement("HE-201")
    @ValueSource(
            strings = {
                "{\"status\": \"ENDED\", \"problem\": \"The brakes are loose\"}",
                "{\"problem\": \"\"}",
                "{\"problem\": \"   \"}",
                "{\"problem\": null}"
            })
    void whenTheReportIsInvalidOrComesWithTheEnd_then400AndNothingChanges(String body) {
        assertThat(patch(body, courier())).hasStatus(HttpStatus.BAD_REQUEST);
        then(endUse).shouldHaveNoInteractions();
        then(reportProblem).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-201")
    void whenTheProblemHasTheMaximumLength_thenItIsReported() {
        String longest = "a".repeat(500);
        given(reportProblem.report(RITA, 7L, longest)).willReturn(inUse().reportProblem(longest));

        assertThat(patch("{\"problem\": \"" + longest + "\"}", courier())).hasStatus(HttpStatus.OK);
    }

    @Test
    @Requirement("HE-201")
    void whenTheProblemIsOneCharacterTooLong_then400() {
        assertThat(patch("{\"problem\": \"" + "a".repeat(501) + "\"}", courier()))
                .hasStatus(HttpStatus.BAD_REQUEST);
        then(reportProblem).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-201")
    void whenAnotherCourierReportsAProblem_then403() {
        given(reportProblem.report(RITA, 7L, "The brakes are loose"))
                .willThrow(new BookingOfAnotherCourierException(7L));

        assertThat(patch(REPORT, courier())).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    @Requirement("HE-201")
    void whenTheUseIsNoLongerInProgress_then409() {
        given(reportProblem.report(RITA, 7L, "The brakes are loose")).willThrow(new UseNotInProgressException(7L));

        MvcTestResult result = patch(REPORT, courier());

        assertThat(result).hasStatus(HttpStatus.CONFLICT).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    @Requirement("HE-201")
    void whenTheCourierHasNoSuchBooking_thenTheReportIs404() {
        given(reportProblem.report(RITA, 7L, "The brakes are loose")).willThrow(new NoActiveUseException(7L));

        assertThat(patch(REPORT, courier())).hasStatus(HttpStatus.NOT_FOUND);
    }

    @ParameterizedTest
    @Requirement("HE-201")
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    void whenUserIsNotACourier_thenTheReportIs403(String role) {
        assertThat(patch(REPORT, jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role))))
                .hasStatus(HttpStatus.FORBIDDEN);
        then(reportProblem).shouldHaveNoInteractions();
    }

    @Test
    @Requirement("HE-201")
    void whenTheActiveUseHasAReportedProblem_thenTheListShowsIt() {
        given(activeBookings.findActive(RITA)).willReturn(Optional.of(inUse().reportProblem("The brakes are loose")));

        MvcTestResult result =
                mvc.get().uri("/api/v1/bookings?active=true").with(courier()).exchange();

        assertThat(result).bodyJson().extractingPath("$[0].problem").isEqualTo("The brakes are loose");
    }

    @Test
    @Requirement("HE-34")
    void whenTheCourierHasAUseInProgress_thenTheActiveBookingsListIt() {
        given(activeBookings.findActive(RITA)).willReturn(Optional.of(inUse()));

        MvcTestResult result =
                mvc.get().uri("/api/v1/bookings?active=true").with(courier()).exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$[0].id").isEqualTo(7);
        assertThat(result).bodyJson().extractingPath("$[0].status").isEqualTo("IN_USE");
        assertThat(result).bodyJson().extractingPath("$.length()").isEqualTo(1);
    }

    @Test
    @Requirement("HE-34")
    void whenTheCourierHasNoActiveBooking_thenTheListIsEmpty() {
        given(activeBookings.findActive(RITA)).willReturn(Optional.empty());

        MvcTestResult result =
                mvc.get().uri("/api/v1/bookings?active=true").with(courier()).exchange();

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().isStrictlyEqualTo("[]");
    }

    @Test
    @Requirement("HE-34")
    void whenAnOperatorAsksForTheActiveBookings_then403() {
        assertThat(mvc.get()
                        .uri("/api/v1/bookings?active=true")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OPERATOR")))
                        .exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
    }
}
