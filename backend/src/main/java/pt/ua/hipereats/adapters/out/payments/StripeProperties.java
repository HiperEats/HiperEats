package pt.ua.hipereats.adapters.out.payments;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the chain's charges are paid (HE-204, BR7).
 *
 * <p>The secret key comes from the environment variable {@code STRIPE_SECRET_KEY} (GitHub Secrets in CI, the
 * {@code .env} file in Docker Compose); it is never written in the repository. It must be a test key: the
 * platform charges only in test mode, see {@link StripePaymentGateway}.
 *
 * @param secretKey           the Stripe key of test mode ({@code sk_test_...} or {@code rk_test_...}); empty until it is set
 * @param testPaymentMethod   the test payment method the charges are paid with; a Stripe test card by default
 */
@ConfigurationProperties("hipereats.payments.stripe")
public record StripeProperties(
        String secretKey, @DefaultValue("pm_card_visa") String testPaymentMethod) {}
