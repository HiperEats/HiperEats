package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The OpenAPI description and Swagger UI (HE-381): open to everyone, and they describe every
 * endpoint of {@code /api/v1}, which still needs a token.
 */
@IntegrationTest
class OpenApiIT {

    @Autowired
    private RestTestClient client;

    @Autowired
    private JsonMapper json;

    /** Every endpoint the application really serves, from Spring MVC itself. */
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Test
    void whenTheApiDescriptionIsRequestedWithoutToken_thenEveryApiV1EndpointIsListed() {
        JsonNode paths = apiDocs().get("paths");

        List<String> missing = new ArrayList<>();
        mappings.getHandlerMethods()
                .keySet()
                .forEach(info -> info.getPatternValues().stream()
                        .filter(path -> path.startsWith("/api/v1/"))
                        .forEach(path -> info.getMethodsCondition().getMethods().forEach(method -> {
                            String verb = method.name().toLowerCase(Locale.ROOT);
                            if (!paths.has(path) || !paths.get(path).has(verb)) {
                                missing.add(method + " " + path);
                            }
                        })));
        assertThat(missing).isEmpty();
    }

    @Test
    void whenTheApiDescriptionIsRequested_thenEveryApiV1OperationHasASummaryAndItsStatusCodes() {
        JsonNode paths = apiDocs().get("paths");

        List<String> incomplete = new ArrayList<>();
        paths.properties()
                .forEach(path -> path.getValue().properties().forEach(operation -> {
                    JsonNode body = operation.getValue();
                    String name = operation.getKey().toUpperCase(Locale.ROOT) + " " + path.getKey();
                    if (!body.hasNonNull("summary")
                            || body.get("summary").asString().isBlank()) {
                        incomplete.add(name + ": no summary");
                    }
                    if (!body.has("responses")
                            || !body.get("responses").has("200")
                                    && !body.get("responses").has("201")) {
                        incomplete.add(name + ": no success status");
                    }
                    if (!isLogIn(path.getKey()) && !body.get("responses").has("401")) {
                        incomplete.add(name + ": no 401");
                    }
                }));
        assertThat(incomplete).isEmpty();
    }

    @Test
    void whenTheApiDescriptionIsRequested_thenTheProtectedEndpointsAskForABearerToken() {
        JsonNode docs = apiDocs();

        JsonNode scheme = docs.at("/components/securitySchemes/bearerAuth");
        assertThat(scheme.get("type").asString()).isEqualTo("http");
        assertThat(scheme.get("scheme").asString()).isEqualTo("bearer");
        assertThat(scheme.get("bearerFormat").asString()).isEqualTo("JWT");
        assertThat(docs.at("/security/0").has("bearerAuth"))
                .as("every endpoint needs the token, unless it says otherwise")
                .isTrue();
        JsonNode logIn = docs.at("/paths/~1api~1v1~1sessions/post");
        assertThat(logIn.has("security") && logIn.get("security").isEmpty())
                .as("logging in needs no token")
                .isTrue();
    }

    @Test
    void whenTheApiDescriptionIsRequested_thenTheAvailableScootersListingNamesItsFilter() {
        JsonNode parameters = apiDocs().at("/paths/~1api~1v1~1scooters/get/parameters");

        List<String> required = new ArrayList<>();
        parameters.forEach(parameter -> {
            if (parameter.path("required").asBoolean()) {
                required.add(parameter.get("name").asString());
            }
        });
        assertThat(required).containsExactlyInAnyOrder("available", "deliveryDistanceKm");
    }

    @Test
    void whenSwaggerUiIsOpenedWithoutToken_thenItIsServed() {
        client.get().uri("/swagger-ui.html").exchange().expectStatus().is3xxRedirection();
        client.get()
                .uri("/swagger-ui/index.html")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .value(page -> assertThat(page).contains("Swagger UI"));
    }

    @Test
    void whenTheDocumentationIsPublic_thenTheApiStillNeedsAToken() {
        client.get().uri("/api/v1/stores").exchange().expectStatus().isUnauthorized();
    }

    private JsonNode apiDocs() {
        String body = client.get()
                .uri("/v3/api-docs")
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(String.class)
                .getResponseBody();
        return json.readTree(body);
    }

    private static boolean isLogIn(String path) {
        return path.equals("/api/v1/sessions");
    }
}
