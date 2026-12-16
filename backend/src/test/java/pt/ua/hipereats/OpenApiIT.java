package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;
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

    private static final Pattern STORY_KEY = Pattern.compile("\\bHE-\\d+\\b");

    /** What springdoc writes when the code says nothing: the reason phrase of the status. */
    private static final Set<String> GENERIC_DESCRIPTIONS =
            Set.of("OK", "Created", "Bad Request", "Forbidden", "Not Found", "Conflict", "default response");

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
                    if (!isPublic(path.getKey(), body) && !body.get("responses").has("401")) {
                        incomplete.add(name + ": no 401");
                    }
                }));
        assertThat(incomplete).isEmpty();
    }

    @Test
    @Requirement("HE-495")
    void whenTheApiDescriptionIsRequested_thenEveryApiV1OperationNamesTheStoryItServes() {
        JsonNode paths = apiDocs().get("paths");

        List<String> undescribed = new ArrayList<>();
        forEachOperation(paths, (name, operation) -> {
            String description = operation.path("description").asString("");
            if (!STORY_KEY.matcher(description).find()) {
                undescribed.add(name);
            }
        });
        assertThat(undescribed)
                .as("operations whose description does not name the story they serve (HE-<n>)")
                .isEmpty();
    }

    @Test
    @Requirement("HE-63")
    void whenTwoListingsShareThePathOfTheScooters_thenTheOperationDescribesBoth() {
        // The listing of the courier (HE-31) and the one of the operator and technicians (HE-63) are two
        // handlers of GET /api/v1/scooters; the API description has one operation, so it must cover both.
        JsonNode operation = apiDocs().get("paths").get("/api/v1/scooters").get("get");

        String description = operation.path("description").asString("");
        assertThat(description).contains("HE-31", "HE-63");
        assertThat(operation.get("responses").propertyNames()).contains("200", "400", "403");
    }

    @Test
    @Requirement("HE-39")
    void whenTwoListingsShareThePathOfTheBookings_thenTheOperationDescribesBoth() {
        // The use in progress (HE-34) and the courier's uses (HE-39) are two handlers of GET /api/v1/bookings;
        // the API description has one operation, so it must cover both.
        JsonNode operation = apiDocs().get("paths").get("/api/v1/bookings").get("get");

        String description = operation.path("description").asString("");
        assertThat(description).contains("HE-34", "HE-39");
        assertThat(operation.get("responses").propertyNames()).contains("200", "401", "403");
    }

    @Test
    @Requirement("HE-495")
    void whenTheApiDescriptionIsRequested_thenEveryParameterOfAnApiV1OperationIsDescribed() {
        JsonNode paths = apiDocs().get("paths");

        List<String> undescribed = new ArrayList<>();
        forEachOperation(
                paths,
                (name, operation) -> operation.path("parameters").forEach(parameter -> {
                    if (parameter.path("description").asString("").isBlank()) {
                        undescribed.add(name + ": " + parameter.get("name").asString());
                    }
                }));
        assertThat(undescribed).isEmpty();
    }

    @Test
    @Requirement("HE-495")
    void whenTheApiDescriptionIsRequested_thenEveryFieldOfARequestBodyIsDescribed() {
        JsonNode docs = apiDocs();

        List<String> undescribed = new ArrayList<>();
        forEachOperation(
                docs.get("paths"),
                (name, operation) -> operation
                        .path("requestBody")
                        .path("content")
                        .forEach(media -> {
                            JsonNode schema = resolve(docs, media.path("schema"));
                            schema.path("properties").properties().forEach(property -> {
                                JsonNode field = resolve(docs, property.getValue());
                                if (property.getValue()
                                                .path("description")
                                                .asString("")
                                                .isBlank()
                                        && field.path("description")
                                                .asString("")
                                                .isBlank()) {
                                    undescribed.add(name + ": " + property.getKey());
                                }
                            });
                        }));
        assertThat(undescribed).isEmpty();
    }

    @Test
    @Requirement("HE-495")
    void whenTheApiDescriptionIsRequested_thenEveryStatusCodeOfAnApiV1OperationSaysItsCause() {
        JsonNode paths = apiDocs().get("paths");

        List<String> undescribed = new ArrayList<>();
        forEachOperation(
                paths,
                (name, operation) -> operation.path("responses").properties().forEach(response -> {
                    String description = response.getValue().path("description").asString("");
                    if (description.isBlank() || GENERIC_DESCRIPTIONS.contains(description)) {
                        undescribed.add(name + ": " + response.getKey());
                    }
                }));
        assertThat(undescribed).isEmpty();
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
    @Requirement("HE-206")
    void whenTheApiDescriptionIsRequested_thenTheScooterAndStoreOfAChargeAreDescribed() {
        JsonNode docs = apiDocs();

        JsonNode listing = docs.at("/paths/~1api~1v1~1charges/get/responses/200/content/application~1json/schema");
        JsonNode charge = resolve(docs, resolve(docs, listing).path("items"));

        List<String> undescribed = new ArrayList<>();
        for (String field : List.of("scooterCode", "storeName")) {
            if (resolve(docs, charge.at("/properties/" + field))
                    .path("description")
                    .asString("")
                    .isBlank()) {
                undescribed.add(field);
            }
        }
        assertThat(undescribed).as("fields HE-206 added, without a description").isEmpty();
    }

    @Test
    @Requirement("HE-206")
    void whenTheApiDescriptionIsRequested_thenTheChargesListingNamesHE206() {
        JsonNode operation = apiDocs().at("/paths/~1api~1v1~1charges/get");

        assertThat(operation.path("description").asString("")).contains("HE-206");
    }

    @Test
    @Requirement("HE-873")
    void whenTheApiDescriptionIsRequested_thenTheFiveGbfsRoutesAreListedAsPublicWithoutA401() {
        JsonNode paths = apiDocs().get("paths");

        List<String> wrong = new ArrayList<>();
        for (String file :
                List.of("gbfs", "system_information", "vehicle_types", "station_information", "station_status")) {
            JsonNode operation = paths.path("/gbfs/" + file + ".json").path("get");
            if (operation.isMissingNode()) {
                wrong.add(file + ": not listed");
                continue;
            }
            if (!operation.has("security") || !operation.get("security").isEmpty()) {
                wrong.add(file + ": not marked public");
            }
            if (operation.path("responses").has("401")) {
                wrong.add(file + ": has a 401");
            }
        }
        assertThat(wrong).isEmpty();
    }

    @Test
    @Requirement("HE-873")
    void whenTheApiDescriptionIsRequested_thenTheProtectedOperationsStillHaveTheir401() {
        JsonNode operation = apiDocs().at("/paths/~1api~1v1~1stores/get");

        assertThat(operation.at("/responses/401/description").asString("")).isNotBlank();
        assertThat(operation.path("security").isMissingNode()
                        || !operation.get("security").isEmpty())
                .as("a protected operation keeps the bearer token requirement")
                .isTrue();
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

    private static void forEachOperation(JsonNode paths, BiConsumer<String, JsonNode> action) {
        paths.properties()
                .forEach(path -> path.getValue()
                        .properties()
                        .forEach(operation -> action.accept(
                                operation.getKey().toUpperCase(Locale.ROOT) + " " + path.getKey(),
                                operation.getValue())));
    }

    /** The schema itself, or the one of components/schemas it refers to with $ref. */
    private static JsonNode resolve(JsonNode docs, JsonNode schema) {
        String ref = schema.path("$ref").asString("");
        return ref.isEmpty() ? schema : docs.at(ref.substring(1));
    }

    /** Logging in and the GBFS feed need no token: their operations ask for no security. */
    private static boolean isPublic(String path, JsonNode operation) {
        return path.equals("/api/v1/sessions")
                || path.startsWith("/gbfs/")
                        && operation.has("security")
                        && operation.get("security").isEmpty();
    }
}
