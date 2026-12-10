package pt.ua.hipereats.adapters.out.payments;

import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.PaymentIntentCreateParams;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.PaymentGateway;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.PaymentFailedException;

/**
 * The chain's charges paid in Stripe, in test mode (HE-204, BR7). The only class that uses the Stripe SDK.
 *
 * <p>Without a key the charge fails (FAILED) and the use still ends, so the application starts without one.
 * A live key is refused at start-up: the platform charges only in test mode.
 */
@Component
@EnableConfigurationProperties(StripeProperties.class)
class StripePaymentGateway implements PaymentGateway {

    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS = 10_000;

    private final StripeProperties properties;

    StripePaymentGateway(StripeProperties properties) {
        this.properties = properties;
        if (isConfigured() && !isTestKey(properties.secretKey())) {
            throw new IllegalStateException(
                    "The Stripe key must be a test key (sk_test_ or rk_test_): the platform charges only in test mode");
        }
    }

    @Override
    public String charge(Charge charge) {
        if (!isConfigured()) {
            throw new PaymentFailedException("Stripe is not configured");
        }
        PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                .setAmount(charge.amount().movePointRight(2).longValueExact())
                .setCurrency("eur")
                .setPaymentMethod(properties.testPaymentMethod())
                .setConfirm(true)
                .putMetadata("booking_id", String.valueOf(charge.bookingId()))
                .build();
        // The charge id as idempotency key: a retried request never charges the chain twice.
        RequestOptions options = RequestOptions.builder()
                .setApiKey(properties.secretKey())
                .setIdempotencyKey("hipereats-charge-" + charge.id())
                .setConnectTimeout(CONNECT_TIMEOUT_MS)
                .setReadTimeout(READ_TIMEOUT_MS)
                .build();
        try {
            return PaymentIntent.create(params, options).getId();
        } catch (StripeException refusedOrSilent) {
            throw new PaymentFailedException(
                    "Stripe refused the charge or did not answer: " + refusedOrSilent.getMessage());
        }
    }

    private boolean isConfigured() {
        return properties.secretKey() != null && !properties.secretKey().isBlank();
    }

    /** A secret key (sk_test_) or a restricted key (rk_test_), both of test mode. */
    private static boolean isTestKey(String key) {
        return key.startsWith("sk_test_") || key.startsWith("rk_test_");
    }
}
