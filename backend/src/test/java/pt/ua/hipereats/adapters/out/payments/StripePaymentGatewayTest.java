package pt.ua.hipereats.adapters.out.payments;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.stripe.Stripe;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.PaymentFailedException;

/**
 * The Stripe adapter (HE-204), against a fake Stripe on this machine: the SDK is pointed at a local HTTP
 * server, so that the tests never call the real Stripe.
 */
class StripePaymentGatewayTest {

    private static final Instant AT = Instant.parse("2026-12-10T19:40:00Z");
    private static final String TEST_KEY = "sk_test_not_a_real_key";
    private static final String RESTRICTED_TEST_KEY = "rk_test_not_a_real_key";
    private static final String PAYMENT_METHOD = "pm_card_visa";

    private String previousBase;
    private HttpServer fakeStripe;
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final AtomicReference<String> lastIdempotencyKey = new AtomicReference<>();
    private final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String reply = "{\"id\":\"pi_test_1\",\"object\":\"payment_intent\",\"status\":\"succeeded\"}";

    @BeforeEach
    void startFakeStripe() throws IOException {
        previousBase = Stripe.getApiBase();
        fakeStripe = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        fakeStripe.createContext("/v1/payment_intents", exchange -> {
            requests.incrementAndGet();
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            lastIdempotencyKey.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (var out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        fakeStripe.start();
        Stripe.overrideApiBase("http://127.0.0.1:" + fakeStripe.getAddress().getPort());
    }

    @AfterEach
    void stopFakeStripe() {
        Stripe.overrideApiBase(previousBase);
        fakeStripe.stop(0);
    }

    @Test
    @Requirement("HE-204")
    void whenNoKeyIsConfigured_thenTheChargeFailsWithoutCallingStripe() {
        StripePaymentGateway gateway = new StripePaymentGateway(new StripeProperties("", PAYMENT_METHOD));

        assertThatThrownBy(() -> gateway.charge(charge()))
                .isInstanceOf(PaymentFailedException.class)
                .hasMessageContaining("not configured");
        assertThat(requests.get()).isZero();
    }

    @Test
    @Requirement("HE-204")
    void whenALiveKeyIsConfigured_thenTheBackendRefusesToStart() {
        assertThatThrownBy(
                        () -> new StripePaymentGateway(new StripeProperties("sk_live_not_a_real_key", PAYMENT_METHOD)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test key");
    }

    @Test
    @Requirement("HE-204")
    void whenARestrictedTestKeyIsConfigured_thenTheBackendStarts() {
        assertThatCode(() -> new StripePaymentGateway(new StripeProperties(RESTRICTED_TEST_KEY, PAYMENT_METHOD)))
                .doesNotThrowAnyException();
    }

    @Test
    @Requirement("HE-204")
    void whenARestrictedLiveKeyIsConfigured_thenTheBackendRefusesToStart() {
        assertThatThrownBy(
                        () -> new StripePaymentGateway(new StripeProperties("rk_live_not_a_real_key", PAYMENT_METHOD)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("test key");
    }

    @Test
    @Requirement("HE-204")
    void whenARestrictedTestKeyCharges_thenStripeReceivesItAsTheBearerKey() {
        String reference =
                new StripePaymentGateway(new StripeProperties(RESTRICTED_TEST_KEY, PAYMENT_METHOD)).charge(charge());

        assertThat(reference).isEqualTo("pi_test_1");
        assertThat(lastAuthorization.get()).isEqualTo("Bearer " + RESTRICTED_TEST_KEY);
    }

    @Test
    @Requirement("HE-204")
    void whenStripeAcceptsTheCharge_thenItsPaymentIsTheReferenceOfTheCharge() {
        String reference = gateway().charge(charge());

        assertThat(reference).isEqualTo("pi_test_1");
        assertThat(URLDecoder.decode(lastBody.get(), StandardCharsets.UTF_8).split("&"))
                .contains(
                        "amount=200",
                        "currency=eur",
                        "payment_method=" + PAYMENT_METHOD,
                        "confirm=true",
                        "metadata[type]=OVERTIME",
                        "metadata[booking_id]=7");
        assertThat(lastIdempotencyKey.get()).isEqualTo("hipereats-charge-5-" + AT.toEpochMilli());
        assertThat(lastAuthorization.get()).isEqualTo("Bearer " + TEST_KEY);
    }

    @Test
    @Requirement("HE-205")
    void whenADamageChargeIsPaid_thenStripeIsToldItsTicketAndNoUse() {
        String reference =
                gateway().charge(Charge.damage(3L, new BigDecimal("600.00"), AT).withId(9L));

        assertThat(reference).isEqualTo("pi_test_1");
        assertThat(URLDecoder.decode(lastBody.get(), StandardCharsets.UTF_8).split("&"))
                .contains("amount=60000", "metadata[type]=DAMAGE", "metadata[maintenance_ticket_id]=3")
                .noneMatch(field -> field.startsWith("metadata[booking_id]"));
    }

    @Test
    @Requirement("HE-204")
    void whenStripeRefusesTheCard_thenTheChargeFails() {
        status = 402;
        reply =
                "{\"error\":{\"type\":\"card_error\",\"code\":\"card_declined\",\"message\":\"Your card was declined.\"}}";

        assertThatThrownBy(() -> gateway().charge(charge()))
                .isInstanceOf(PaymentFailedException.class)
                .hasMessageContaining("refused");
    }

    @Test
    @Requirement("HE-204")
    void whenAPaymentIsMade_thenStripeIsToldNotToRedirectTheCustomer() {
        gateway().charge(charge());

        assertThat(URLDecoder.decode(lastBody.get(), StandardCharsets.UTF_8).split("&"))
                .contains(
                        "automatic_payment_methods[enabled]=true", "automatic_payment_methods[allow_redirects]=never");
    }

    @Test
    @Requirement("HE-204")
    void whenStripeDoesNotSayThePaymentSucceeded_thenTheChargeFails() {
        reply = "{\"id\":\"pi_test_1\",\"object\":\"payment_intent\",\"status\":\"requires_action\"}";

        assertThatThrownBy(() -> gateway().charge(charge()))
                .isInstanceOf(PaymentFailedException.class)
                .hasMessageContaining("requires_action");
    }

    @Test
    @Requirement("HE-204")
    void whenStripeRefusesTheCardWithACode_thenTheReasonCarriesThatCode() {
        status = 402;
        reply =
                "{\"error\":{\"type\":\"card_error\",\"code\":\"card_declined\",\"message\":\"Your card was declined.\"}}";

        assertThatThrownBy(() -> gateway().charge(charge()))
                .isInstanceOf(PaymentFailedException.class)
                .hasMessageContaining("card_declined");
    }

    @Test
    @Requirement("HE-204")
    void whenStripeFailsOnItsSide_thenItIsAskedOnlyOnce() {
        status = 500;
        reply = "{\"error\":{\"type\":\"api_error\",\"message\":\"Something went wrong.\"}}";

        assertThatThrownBy(() -> gateway().charge(charge())).isInstanceOf(PaymentFailedException.class);
        assertThat(requests.get()).isEqualTo(1);
    }

    @Test
    @Requirement("HE-204")
    void whenStripeCannotBeReached_thenTheChargeFails() throws IOException {
        int closedPort;
        try (ServerSocket free = new ServerSocket(0)) {
            closedPort = free.getLocalPort();
        }
        Stripe.overrideApiBase("http://127.0.0.1:" + closedPort);

        assertThatThrownBy(() -> gateway().charge(charge())).isInstanceOf(PaymentFailedException.class);
    }

    private static StripePaymentGateway gateway() {
        return new StripePaymentGateway(new StripeProperties(TEST_KEY, PAYMENT_METHOD));
    }

    /** The charge of 2 EUR for the use 7, stored as charge 5. */
    private static Charge charge() {
        return Charge.overtime(7L, new BigDecimal("2.00"), AT).withId(5L);
    }
}
