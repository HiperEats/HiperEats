package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import pt.ua.hipereats.application.DeliveryNotAllowedException;
import pt.ua.hipereats.application.DeliveryRequiredException;
import pt.ua.hipereats.application.OrderAlreadyTakenException;
import pt.ua.hipereats.application.OrderNotFoundException;
import pt.ua.hipereats.application.OrderOfAnotherStoreException;
import pt.ua.hipereats.application.ReservationExpiredException;
import pt.ua.hipereats.application.port.in.CourierBookingQuery;
import pt.ua.hipereats.application.port.in.StartUseCommand;
import pt.ua.hipereats.application.port.in.StartUseUseCase;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingRefusedException;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterStateChangeRefusedException;

/** POST /api/v1/bookings: a courier starts a use (HE-32). */
@WebMvcTest(BookingController.class)
@Import(SecurityConfiguration.class)
@Requirement("HE-32")
class BookingControllerTest {

    private static final String RITA = "rita@example.test";
    private static final String BOOKINGS = "/api/v1/bookings";
    private static final String BODY = """
            {"scooterCode": "AV-01", "orderId": 5}
            """;
    private static final StartUseCommand COMMAND = new StartUseCommand("AV-01", 5L);

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private StartUseUseCase startUse;

    @MockitoBean
    private CourierBookingQuery bookings;

    private static final Booking USE = new Booking(
            42L,
            1L,
            "AV-01",
            BookingStatus.IN_USE,
            "Rua Direita 10, Aveiro",
            new BigDecimal("1.5"),
            9L,
            null,
            Instant.parse("2026-12-07T19:40:00Z"));

    private static RequestPostProcessor courier() {
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("email", RITA)
                .build();
        return authentication(
                new JwtAuthenticationToken(token, List.of(new SimpleGrantedAuthority("ROLE_COURIER")), RITA));
    }

    private MvcTestResult post(String body, RequestPostProcessor user) {
        return mvc.post()
                .uri(BOOKINGS)
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    @Test
    void whenCourierStartsAUse_then201WithTheUseAndItsLocation() {
        given(startUse.start(RITA, COMMAND))
                .willReturn(new Booking(
                        42L,
                        1L,
                        "AV-01",
                        BookingStatus.IN_USE,
                        "Rua Direita 10, Aveiro",
                        new BigDecimal("1.5"),
                        9L,
                        null,
                        Instant.parse("2026-12-07T19:40:00Z")));

        MvcTestResult result = post(BODY, courier());

        assertThat(result).hasStatus(HttpStatus.CREATED).hasHeader("Location", "http://localhost/api/v1/bookings/42");
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"id": 42, "scooterCode": "AV-01", "status": "IN_USE",
                 "deliveryAddress": "Rua Direita 10, Aveiro", "deliveryDistanceKm": 1.5, "shiftId": 9,
                 "reservedAt": null, "startedAt": "2026-12-07T19:40:00Z", "lowBattery": false}
                """);
    }

    @Test
    void whenCourierStartsTheUseOfTheirReservation_thenTheDeliveryMayBeLeftOut() {
        given(startUse.start(RITA, new StartUseCommand("AV-01", null)))
                .willReturn(new Booking(
                        7L,
                        1L,
                        "AV-01",
                        BookingStatus.IN_USE,
                        "Rua",
                        BigDecimal.ONE,
                        9L,
                        Instant.parse("2026-12-07T19:30:00Z"),
                        Instant.parse("2026-12-07T19:40:00Z")));

        assertThat(post("""
                {"scooterCode": "AV-01"}
                """, courier())).hasStatus(HttpStatus.CREATED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    void whenUserIsNotACourier_then403(String role) {
        MvcTestResult result = post(BODY, jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(startUse).should(never()).start(any(), any());
    }

    @Test
    void whenNoToken_then401() {
        assertThat(mvc.post()
                        .uri(BOOKINGS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY)
                        .exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"scooterCode\": \"\"}",
                "{\"orderId\": 5}",
                "{\"scooterCode\": \"AV-01\", \"orderId\": 0}",
                "{\"scooterCode\": \"AV-01\", \"orderId\": -1}",
                "{\"scooterCode\": \"AV-01\", \"orderId\": \"first\"}"
            })
    void whenTheBodyIsInvalid_then400(String body) {
        assertThat(post(body, courier())).hasStatus(HttpStatus.BAD_REQUEST);
        then(startUse).should(never()).start(any(), any());
    }

    @Test
    void whenANewUseHasNoDelivery_then400() {
        given(startUse.start(eq(RITA), any())).willThrow(new DeliveryRequiredException());

        assertThat(post("{\"scooterCode\": \"AV-01\"}", courier())).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void whenABusinessRuleRefusesTheUse_then422NamingTheRule() {
        given(startUse.start(RITA, COMMAND)).willThrow(new BookingRefusedException("BR1", "Battery too low"));

        MvcTestResult result = post(BODY, courier());

        assertThat(result)
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .bodyJson()
                .extractingPath("$.rule")
                .isEqualTo("BR1");
    }

    @Test
    void whenTheScooterIsNotAvailable_then409() {
        given(startUse.start(RITA, COMMAND))
                .willThrow(new ScooterStateChangeRefusedException("AV-01", ScooterState.IN_USE, ScooterState.IN_USE));

        assertThat(post(BODY, courier())).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void whenTheScooterDoesNotExist_then404() {
        given(startUse.start(RITA, COMMAND)).willThrow(new ScooterNotFoundException("AV-01"));

        assertThat(post(BODY, courier())).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    @Requirement("HE-215")
    void whenTheCourierSendsADistance_thenItIsIgnoredAndOnlyTheOrderCounts() {
        given(startUse.start(RITA, COMMAND)).willReturn(USE);

        assertThat(post("""
                {"scooterCode": "AV-01", "orderId": 5, "deliveryDistanceKm": 0.1}
                """, courier())).hasStatus(HttpStatus.CREATED);
        then(startUse).should().start(RITA, COMMAND);
    }

    @Test
    @Requirement("HE-215")
    void whenTheOrderDoesNotExist_then404() {
        given(startUse.start(RITA, COMMAND)).willThrow(new OrderNotFoundException(5));

        assertThat(post(BODY, courier()))
                .hasStatus(HttpStatus.NOT_FOUND)
                .bodyJson()
                .extractingPath("$.title")
                .isEqualTo("Delivery order not found");
    }

    @Test
    @Requirement("HE-215")
    void whenTheOrderIsOfAnotherStore_then422() {
        given(startUse.start(RITA, COMMAND)).willThrow(new OrderOfAnotherStoreException(5));

        assertThat(post(BODY, courier())).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    @Requirement("HE-215")
    void whenAnotherBookingHoldsTheOrder_then409() {
        given(startUse.start(RITA, COMMAND)).willThrow(new OrderAlreadyTakenException(5));

        assertThat(post(BODY, courier())).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void whenADeliveryIsSentForAReservedScooter_then400() {
        given(startUse.start(RITA, COMMAND)).willThrow(new DeliveryNotAllowedException());

        assertThat(post(BODY, courier())).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void whenTheCouriersReservationHasExpired_then409SayingSo() {
        given(startUse.start(RITA, COMMAND)).willThrow(new ReservationExpiredException("AV-01"));

        MvcTestResult result = post(BODY, courier());

        assertThat(result)
                .hasStatus(HttpStatus.CONFLICT)
                .bodyJson()
                .extractingPath("$.title")
                .isEqualTo("Reservation expired");
    }

    @Test
    void whenTheCourierReadsTheirUse_then200WithIt() {
        given(bookings.findForCourier(RITA, 42L)).willReturn(Optional.of(USE));

        assertThat(mvc.get().uri(BOOKINGS + "/42").with(courier()).exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.scooterCode")
                .isEqualTo("AV-01");
    }

    @Test
    @Requirement("HE-199")
    @DisplayName("BR8: the courier's use shows its low-battery alert")
    void whenTheCouriersUseHasALowBatteryAlert_thenItShowsLowBattery() {
        given(bookings.findForCourier(RITA, 42L))
                .willReturn(Optional.of(USE.alertLowBattery(Instant.parse("2026-12-07T19:50:00Z"))));

        assertThat(mvc.get().uri(BOOKINGS + "/42").with(courier()).exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.lowBattery")
                .isEqualTo(true);
    }

    @Test
    @Requirement("HE-199")
    void whenTheCouriersUseHasNoLowBatteryAlert_thenItShowsNoLowBattery() {
        given(bookings.findForCourier(RITA, 42L)).willReturn(Optional.of(USE));

        assertThat(mvc.get().uri(BOOKINGS + "/42").with(courier()).exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.lowBattery")
                .isEqualTo(false);
    }

    @Test
    @Requirement("HE-201")
    void whenTheCouriersUseHasNoProblem_thenTheProblemKeyIsLeftOut() {
        given(bookings.findForCourier(RITA, 42L)).willReturn(Optional.of(USE));

        assertThat(mvc.get().uri(BOOKINGS + "/42").with(courier()).exchange())
                .hasStatusOk()
                .bodyJson()
                .doesNotHavePath("$.problem");
    }

    @Test
    @Requirement("HE-201")
    void whenTheCouriersUseHasAProblem_thenItIsShownAsTheCourierWroteIt() {
        given(bookings.findForCourier(RITA, 42L)).willReturn(Optional.of(USE.reportProblem("The brakes are loose")));

        assertThat(mvc.get().uri(BOOKINGS + "/42").with(courier()).exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.problem")
                .isEqualTo("The brakes are loose");
    }

    @Test
    void whenTheBookingIsNotTheCouriers_then404() {
        given(bookings.findForCourier(RITA, 43L)).willReturn(Optional.empty());

        assertThat(mvc.get().uri(BOOKINGS + "/43").with(courier()).exchange()).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void whenAnotherRoleReadsABooking_then403() {
        assertThat(mvc.get()
                        .uri(BOOKINGS + "/42")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_OPERATOR")))
                        .exchange())
                .hasStatus(HttpStatus.FORBIDDEN);
    }
}
