package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.PlatformHealth;
import pt.ua.hipereats.application.port.in.PlatformHealthQuery;
import pt.ua.hipereats.domain.account.Role;

/** The health page of the admin (HE-486): the components of the platform and the accounts of each role. */
@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Platform health")
public class PlatformHealthController {

    private final PlatformHealthQuery query;

    public PlatformHealthController(PlatformHealthQuery query) {
        this.query = query;
    }

    @GetMapping("/platform-health")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(
            summary = "The health of the platform components and the accounts of each role",
            description = "HE-486: the backend, the database, the MQTT broker and the simulator, each up or down, "
                    + "and the number of accounts of each role. Only admins.")
    @ApiResponse(responseCode = "200", description = "The components and the accounts of each role")
    @ApiResponse(responseCode = "401", description = "No valid token was sent")
    @ApiResponse(responseCode = "403", description = "Not an admin")
    public PlatformHealthResponse health() {
        PlatformHealth health = query.check();
        return new PlatformHealthResponse(
                health.components().stream()
                        .map(status -> new ComponentResponse(status.name(), status.up()))
                        .toList(),
                health.accountsByRole());
    }

    public record PlatformHealthResponse(List<ComponentResponse> components, Map<Role, Long> accountsByRole) {}

    public record ComponentResponse(String name, boolean up) {}
}
