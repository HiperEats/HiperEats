package pt.ua.hipereats.adapters.in.startup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.in.FirstAdminUseCase;

/**
 * At start-up, creates the first admin when the platform has none (HE-35), so that someone can log
 * in on a new installation and create the other accounts. When the admin cannot be created (Keycloak
 * down, a password against the policy, an invalid or already used email), the backend still starts
 * and says why in the log; fix the configuration or restart it to try again.
 */
@Component
@EnableConfigurationProperties(FirstAdminProperties.class)
public class FirstAdminInitializer implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(FirstAdminInitializer.class);

    private final FirstAdminUseCase firstAdmin;
    private final FirstAdminProperties properties;

    public FirstAdminInitializer(FirstAdminUseCase firstAdmin, FirstAdminProperties properties) {
        this.firstAdmin = firstAdmin;
        this.properties = properties;
    }

    @Override
    public void run(ApplicationArguments args) {
        String email = properties.email();
        if (email == null || email.isBlank()) {
            return;
        }
        if (properties.password() == null || properties.password().isEmpty()) {
            LOG.warn("FIRST_ADMIN_EMAIL is set but FIRST_ADMIN_PASSWORD is not: no first admin was created");
            return;
        }
        try {
            if (firstAdmin.createFirstAdminIfNone(email, properties.password())) {
                LOG.info("Created the first admin {}", email);
            }
        } catch (RuntimeException e) {
            // Keycloak down, a password against the policy, an invalid email or one already used by
            // another account: the backend starts all the same and the log says why.
            LOG.error(
                    "Could not create the first admin {}: {}. Restart the backend to try again.",
                    email,
                    e.getMessage());
        }
    }
}
