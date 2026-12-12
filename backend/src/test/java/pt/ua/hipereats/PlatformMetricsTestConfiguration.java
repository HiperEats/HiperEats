package pt.ua.hipereats;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Replaces Prometheus with a fake in the tests that start the whole application (HE-485). */
@TestConfiguration(proxyBeanMethods = false)
public class PlatformMetricsTestConfiguration {

    @Bean
    @Primary
    FakePlatformMetrics fakePlatformMetrics() {
        return new FakePlatformMetrics();
    }
}
