package pt.ua.hipereats;

import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.MountableFile;

/**
 * A real Keycloak for the integration tests (HE-195), started in Docker by Testcontainers, with the
 * same image as docker-compose.yml and the realms of the repository ({@code infra/keycloak}), so the
 * tests log in exactly as the application does. It imports the staging realm too, as production
 * does: a mistake in that file fails the tests instead of stopping production's Keycloak (HE-493).
 *
 * <p>Like {@link PostgresTestcontainersConfiguration}, tests do not import it directly: they use
 * {@link IntegrationTest}, so the whole {@code ./mvnw verify} run shares one Keycloak.
 */
@TestConfiguration(proxyBeanMethods = false)
public class KeycloakTestcontainersConfiguration {

    /** Same image as docker-compose.yml. */
    static final String IMAGE = "quay.io/keycloak/keycloak:26.4.2";

    /** Secret of the backend's client in the tests only (synthetic, not used anywhere else). */
    static final String CLIENT_SECRET = "test-only-client-secret-of-at-least-32-chars";

    private static final int PORT = 8080;

    @Bean
    GenericContainer<?> keycloak() {
        return new GenericContainer<>(IMAGE)
                .withEnv("KEYCLOAK_CLIENT_SECRET", CLIENT_SECRET)
                .withCopyFileToContainer(
                        MountableFile.forHostPath("../infra/keycloak/hipereats-realm.json"),
                        "/opt/keycloak/data/import/hipereats-realm.json")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("../infra/keycloak/hipereats-staging-realm.json"),
                        "/opt/keycloak/data/import/hipereats-staging-realm.json")
                .withCommand("start-dev", "--import-realm")
                .withExposedPorts(PORT)
                .waitingFor(Wait.forHttp("/realms/hipereats").forPort(PORT).withStartupTimeout(Duration.ofMinutes(3)));
    }

    /** Points the backend at this Keycloak, as {@code KEYCLOAK_URL} and the secret do in Docker Compose. */
    @Bean
    DynamicPropertyRegistrar keycloakProperties(GenericContainer<?> keycloak) {
        return registry -> {
            registry.add(
                    "hipereats.keycloak.url",
                    () -> "http://" + keycloak.getHost() + ":" + keycloak.getMappedPort(PORT));
            registry.add("hipereats.keycloak.client-secret", () -> CLIENT_SECRET);
        };
    }
}
