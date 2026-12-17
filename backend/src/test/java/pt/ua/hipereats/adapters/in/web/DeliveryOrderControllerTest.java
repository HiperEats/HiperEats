package pt.ua.hipereats.adapters.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pt.ua.hipereats.application.port.in.OpenOrdersQuery;
import pt.ua.hipereats.domain.fleet.DeliveryRadiusRule;
import pt.ua.hipereats.domain.order.DeliveryOrder;

/** GET /api/v1/orders?open=true: the open delivery orders (HE-215) say whether they are within the radius (HE-1464). */
@WebMvcTest(DeliveryOrderController.class)
@Import({SecurityConfiguration.class, DeliveryOrderControllerTest.RealRule.class})
class DeliveryOrderControllerTest {

    private static final String RITA = "rita@example.test";

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private OpenOrdersQuery openOrders;

    /** The real rule, with the 3 km of the specification: the boundary values test the rule itself. */
    @TestConfiguration
    static class RealRule {

        @Bean
        DeliveryRadiusRule deliveryRadiusRule() {
            return new DeliveryRadiusRule(new BigDecimal("3"));
        }
    }

    @Requirement("HE-215")
    @ParameterizedTest(name = "an order {0} km away: within the radius is {1}")
    @DisplayName("BR2: each open order says whether it is within the delivery radius of the store")
    @CsvSource({"3.00,true", "3.01,false", "3.23,false", "1.50,true"})
    void eachOpenOrderSaysWhetherItIsWithinTheDeliveryRadius(String distance, boolean within) {
        BigDecimal km = new BigDecimal(distance);
        Jwt token = Jwt.withTokenValue("token")
                .header("alg", "none")
                .claim("email", RITA)
                .build();
        given(openOrders.openOrdersFor(RITA))
                .willReturn(
                        List.of(new DeliveryOrder(7, 1, "Rua de Aveiro 5", km, Instant.parse("2026-12-01T10:00:00Z"))));

        var result = mvc.get()
                .uri("/api/v1/orders?open=true")
                .with(authentication(
                        new JwtAuthenticationToken(token, List.of(new SimpleGrantedAuthority("ROLE_COURIER")), RITA)))
                .exchange();

        assertThat(result)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$[0].withinDeliveryRadius")
                .isEqualTo(within);
        assertThat(result).bodyJson().extractingPath("$[0].deliveryRadiusKm").isEqualTo(3);
    }
}
