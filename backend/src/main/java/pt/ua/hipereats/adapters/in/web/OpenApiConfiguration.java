package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ProblemDetail;

/**
 * The OpenAPI description of the REST API (HE-381), served at {@code /v3/api-docs} and shown by
 * Swagger UI at {@code /swagger-ui.html}. Both are open to everyone (see {@link SecurityConfiguration});
 * the API itself still needs a token.
 *
 * <p>Each endpoint states its own summary and status codes next to it, in its controller. This class
 * adds what is the same for all of them: the bearer token, so the "Authorize" button of Swagger UI
 * sends it, the {@code 401} of every endpoint that needs it, and the {@link ProblemDetail} body of
 * every error.
 */
@Configuration
public class OpenApiConfiguration {

    static final String BEARER_TOKEN = "bearerAuth";

    private static final String PROBLEM_DETAIL = "ProblemDetail";

    @Bean
    OpenAPI hipereatsOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("HiperEats API")
                        .version("v1")
                        .description("Fleet-as-a-service of electric scooters for the couriers of a hypermarket"
                                + " chain. Log in with POST /api/v1/sessions, then send the access token as"
                                + " \"Authorization: Bearer <token>\" (in Swagger UI: the Authorize button)."))
                .components(new Components()
                        .addSecuritySchemes(
                                BEARER_TOKEN,
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .description("The accessToken of POST /api/v1/sessions")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_TOKEN));
    }

    /**
     * Adds the {@code 401} to every operation that needs a token (those that do not, such as
     * logging in, declare an empty security list) and gives every error response the
     * {@link ProblemDetail} body that {@link ApiExceptionHandler} writes.
     */
    @Bean
    OpenApiCustomizer errorResponses() {
        return openApi -> {
            openApi.getComponents()
                    .addSchemas(
                            PROBLEM_DETAIL,
                            ModelConverters.getInstance()
                                    .resolveAsResolvedSchema(new AnnotatedType(ProblemDetail.class))
                                    .schema);
            openApi.getPaths().values().stream()
                    .flatMap(path -> path.readOperations().stream())
                    .forEach(OpenApiConfiguration::describeErrors);
        };
    }

    private static void describeErrors(Operation operation) {
        if (operation.getSecurity() == null || !operation.getSecurity().isEmpty()) {
            operation
                    .getResponses()
                    .putIfAbsent(
                            "401", new ApiResponse().description("Not logged in, or the token is invalid or expired"));
        }
        operation.getResponses().forEach((status, response) -> {
            if (status.startsWith("4") || status.startsWith("5")) {
                response.setContent(new Content()
                        .addMediaType(
                                org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                                new MediaType().schema(new Schema<>().$ref(PROBLEM_DETAIL))));
            }
        });
    }
}
