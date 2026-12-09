package pt.ua.hipereats.adapters.in.startup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.in.DemoIdentitiesUseCase;

/**
 * At start-up, gives the demo accounts their identity in Keycloak (HE-477), so that they can log in
 * with DEMO_PASSWORD. Flyway has already loaded the demo data by then. When an identity cannot be
 * created (Keycloak down, a password against the policy), the backend still starts and says why in
 * the log; restart it to try again.
 */
@Component
@EnableConfigurationProperties(DemoProperties.class)
public class DemoIdentitiesInitializer implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(DemoIdentitiesInitializer.class);

    private final DemoIdentitiesUseCase demoIdentities;
    private final DemoProperties properties;

    public DemoIdentitiesInitializer(DemoIdentitiesUseCase demoIdentities, DemoProperties properties) {
        this.demoIdentities = demoIdentities;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (properties.password() == null || properties.password().isEmpty()) {
            return;
        }
        if (properties.emailDomain() == null || properties.emailDomain().isBlank()) {
            // Without a domain no account can be told apart as a demo account (and null would fail).
            LOG.warn("DEMO_PASSWORD is set but hipereats.demo.email-domain is empty: no demo identity is created");
            return;
        }
        try {
            int created = demoIdentities.registerDemoIdentities(properties.emailDomain(), properties.password());
            if (created > 0) {
                LOG.info("Created the identities of {} demo accounts", created);
            }
        } catch (RuntimeException e) {
            LOG.error(
                    "Could not create the identities of the demo accounts: {}. Restart the backend to try again.",
                    e.getMessage());
        }
    }
}
