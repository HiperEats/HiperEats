package pt.ua.hipereats;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces Stripe with a fake in the tests that start the whole application (HE-204). */
@TestConfiguration(proxyBeanMethods = false)
public class PaymentsTestConfiguration {

    @Bean
    @Primary
    FakePaymentGateway fakePaymentGateway() {
        return new FakePaymentGateway();
    }
}
