package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.TechnicianQuery;
import pt.ua.hipereats.domain.account.UserAccount;

/** The technicians an operator can assign a maintenance ticket to (HE-202). */
@RestController
@RequestMapping("/api/v1/technicians")
@Tag(name = "Technicians", description = "The technicians the operator assigns maintenance tickets to")
public class TechnicianController {

    private final TechnicianQuery technicians;

    public TechnicianController(TechnicianQuery technicians) {
        this.technicians = technicians;
    }

    /** The active technicians, so that the operator can choose one (HE-202). */
    @GetMapping
    @PreAuthorize("hasRole('OPERATOR')")
    @Operation(
            summary = "List the active technicians (operator)",
            description = "HE-202: the active accounts of the role TECHNICIAN, whatever their store, ordered by email."
                    + " The operator chooses one of them to assign a maintenance ticket to.")
    @ApiResponse(responseCode = "200", description = "The active technicians, ordered by email")
    @ApiResponse(responseCode = "403", description = "Not an operator")
    public List<TechnicianResponse> list() {
        return technicians.activeTechnicians().stream()
                .map(TechnicianResponse::from)
                .toList();
    }

    /** A technician as the operator chooses one: the id to assign to, the name (if any) and the email. */
    public record TechnicianResponse(Long id, String name, String email) {

        static TechnicianResponse from(UserAccount account) {
            return new TechnicianResponse(account.id(), account.name(), account.email());
        }
    }
}
