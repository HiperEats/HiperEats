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
import pt.ua.hipereats.application.OrderAlreadyTakenException;
import pt.ua.hipereats.application.OrderNotFoundException;
import pt.ua.hipereats.application.OrderOfAnotherStoreException;
import pt.ua.hipereats.application.port.in.CancelReservationUseCase;
import pt.ua.hipereats.application.port.in.ReserveScooterCommand;
import pt.ua.hipereats.application.port.in.ReserveScooterUseCase;
import pt.ua.hipereats.domain.booking.Booking;
import pt.ua.hipereats.domain.booking.BookingNotFoundException;
import pt.ua.hipereats.domain.booking.BookingStatus;
import pt.ua.hipereats.domain.booking.ReservationNoLongerActiveException;

/** /api/v1/bookings/reservations: a courier reserves a scooter (HE-33) and cancels it (HE-38). */
@WebMvcTest(ReservationController.class)
@Import(SecurityConfiguration.class)
class ReservationControllerTest {

    private static final String RITA = "rita@example.test";
    private static final String RESERVATIONS = "/api/v1/bookings/reservations";
    private static final String BODY = """
            {"scooterCode": "AV-01", "orderId": 5}
            """;
    private static final ReserveScooterCommand COMMAND = new ReserveScooterCommand("AV-01", 5L);

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private ReserveScooterUseCase reserve;

    @MockitoBean
    private CancelReservationUseCase cancellation;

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
                .uri(RESERVATIONS)
                .with(user)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .exchange();
    }

    private MvcTestResult delete(String path, RequestPostProcessor user) {
        return mvc.delete().uri(RESERVATIONS + path).with(user).exchange();
    }

    @Requirement("HE-33")
    @Test
    void whenCourierReservesAScooter_then201WithTheReservationAndItsLocation() {
        given(reserve.reserve(RITA, COMMAND))
                .willReturn(new Booking(
                        42L,
                        1L,
                        "AV-01",
                        BookingStatus.RESERVED,
                        "Rua Direita 10, Aveiro",
                        new BigDecimal("1.5"),
                        9L,
                        Instant.parse("2026-12-07T19:00:00Z"),
                        null));

        MvcTestResult result = post(BODY, courier());

        assertThat(result).hasStatus(HttpStatus.CREATED).hasHeader("Location", "http://localhost/api/v1/bookings/42");
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"id": 42, "scooterCode": "AV-01", "status": "RESERVED",
                 "deliveryAddress": "Rua Direita 10, Aveiro", "deliveryDistanceKm": 1.5, "shiftId": 9,
                 "reservedAt": "2026-12-07T19:00:00Z", "startedAt": null, "lowBattery": false}
                """);
    }

    @Requirement("HE-33")
    @Test
    void whenReservationHasNoDelivery_then400AndNothingIsReserved() {
        assertThat(post("""
                {"scooterCode": "AV-01"}
                """, courier())).hasStatus(HttpStatus.BAD_REQUEST);

        then(reserve).should(never()).reserve(any(), any());
    }

    @Requirement("HE-215")
    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"scooterCode\": \"AV-01\", \"orderId\": 0}",
                "{\"scooterCode\": \"AV-01\", \"orderId\": -1}",
                "{\"orderId\": 5}",
                "{\"scooterCode\": \"AV-01\", \"deliveryAddress\": \"Rua\", \"deliveryDistanceKm\": 1}"
            })
    void whenTheOrderIsMissingOrInvalid_then400AndNothingIsReserved(String body) {
        assertThat(post(body, courier())).hasStatus(HttpStatus.BAD_REQUEST);

        then(reserve).should(never()).reserve(any(), any());
    }

    @Requirement("HE-215")
    @Test
    void whenTheOrderDoesNotExist_then404() {
        given(reserve.reserve(RITA, COMMAND)).willThrow(new OrderNotFoundException(5));

        assertThat(post(BODY, courier())).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Requirement("HE-215")
    @Test
    void whenTheOrderIsOfAnotherStore_then422() {
        given(reserve.reserve(RITA, COMMAND)).willThrow(new OrderOfAnotherStoreException(5));

        assertThat(post(BODY, courier())).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Requirement("HE-215")
    @Test
    void whenAnotherBookingHoldsTheOrder_then409() {
        given(reserve.reserve(RITA, COMMAND)).willThrow(new OrderAlreadyTakenException(5));

        assertThat(post(BODY, courier())).hasStatus(HttpStatus.CONFLICT);
    }

    @Requirement("HE-33")
    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    void whenUserIsNotACourier_then403(String role) {
        MvcTestResult result = post(BODY, jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(reserve).should(never()).reserve(any(), any());
    }

    @Requirement("HE-33")
    @Test
    void whenNoToken_then401() {
        assertThat(mvc.post()
                        .uri(RESERVATIONS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY)
                        .exchange())
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Requirement("HE-38")
    @Test
    void whenCourierCancelsAReservation_then200WithTheCancelledReservation() {
        given(cancellation.cancel(RITA, 42L))
                .willReturn(new Booking(
                        42L,
                        1L,
                        "AV-01",
                        BookingStatus.CANCELLED,
                        "Rua Direita 10, Aveiro",
                        new BigDecimal("1.5"),
                        9L,
                        Instant.parse("2026-12-07T19:00:00Z"),
                        null));

        MvcTestResult result = delete("/42", courier());

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("CANCELLED");
        then(cancellation).should().cancel(RITA, 42L);
    }

    @Requirement("HE-38")
    @Test
    @DisplayName("BR5: a reservation that is no longer valid cannot be cancelled")
    void whenTheReservationIsNoLongerValid_then409() {
        given(cancellation.cancel(RITA, 42L)).willThrow(new ReservationNoLongerActiveException(42L));

        assertThat(delete("/42", courier())).hasStatus(HttpStatus.CONFLICT);
        then(cancellation).should().cancel(RITA, 42L);
    }

    @Requirement("HE-38")
    @Test
    void whenTheReservationIsAnotherCouriers_then403() {
        given(cancellation.cancel(RITA, 42L)).willThrow(new BookingOfAnotherCourierException(42L));

        MvcTestResult result = delete("/42", courier());

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(result).bodyJson().extractingPath("$.title").isEqualTo("Booking belongs to another courier");
        then(cancellation).should().cancel(RITA, 42L);
    }

    @Requirement("HE-38")
    @Test
    void whenTheBookingDoesNotExist_then404() {
        given(cancellation.cancel(RITA, 42L)).willThrow(new BookingNotFoundException(42L));

        assertThat(delete("/42", courier())).hasStatus(HttpStatus.NOT_FOUND);
        then(cancellation).should().cancel(RITA, 42L);
    }

    @Requirement("HE-38")
    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "TECHNICIAN", "CHAIN_MANAGER", "ADMIN"})
    void whenNotACourierCancels_then403(String role) {
        MvcTestResult result = delete("/42", jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)));

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        then(cancellation).should(never()).cancel(any(), anyLong());
    }

    @Requirement("HE-38")
    @Test
    void whenCancelHasNoToken_then401() {
        assertThat(mvc.delete().uri(RESERVATIONS + "/42").exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
        then(cancellation).should(never()).cancel(any(), anyLong());
    }
}
