package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.ua.hipereats.application.port.in.AssignTicketUseCase;
import pt.ua.hipereats.application.port.in.OpenTicketsQuery;
import pt.ua.hipereats.application.port.in.SendToMaintenanceUseCase;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/**
 * REST resource of the maintenance tickets. An operator or a technician sees the open ones by deadline
 * (HE-62) and opens one by sending a scooter to maintenance (HE-200); only an operator assigns them
 * (HE-202).
 */
@RestController
@RequestMapping("/api/v1/maintenance-tickets")
@Tag(name = "Maintenance", description = "The maintenance tickets of the scooters")
public class MaintenanceTicketController {

    private final SendToMaintenanceUseCase sendToMaintenance;
    private final AssignTicketUseCase assignTicket;
    private final OpenTicketsQuery openTickets;

    public MaintenanceTicketController(
            SendToMaintenanceUseCase sendToMaintenance,
            AssignTicketUseCase assignTicket,
            OpenTicketsQuery openTickets) {
        this.sendToMaintenance = sendToMaintenance;
        this.assignTicket = assignTicket;
        this.openTickets = openTickets;
    }

    /** The tickets still to be resolved: which to fix first (HE-62) and which to assign (HE-202). */
    @GetMapping
    @PreAuthorize("hasAnyRole('OPERATOR', 'TECHNICIAN')")
    @Operation(
            summary = "List the open tickets by SLA deadline (operator, technician)",
            description =
                    "HE-62, HE-202: the tickets of every store that are not resolved, assigned or not, with the earliest"
                            + " SLA deadline first (BR9), so that the scooters closest to breaching the SLA are fixed"
                            + " first. slaStatus is AT_RISK from the configured warning time before the deadline (30"
                            + " minutes by default) and BREACHED once the deadline has passed (BR16). Each ticket"
                            + " has its scooter, its store, the reason and the technician it is assigned to, if any.")
    @ApiResponse(responseCode = "200", description = "The open tickets, or an empty list when there are none")
    @ApiResponse(responseCode = "403", description = "Not an operator or a technician")
    public List<OpenTicketResponse> list() {
        return openTickets.openTickets().stream().map(OpenTicketResponse::from).toList();
    }

    /** An operator, or a technician, sends an available scooter to maintenance, which opens its ticket. */
    @PostMapping
    @PreAuthorize("hasAnyRole('OPERATOR', 'TECHNICIAN')")
    @Operation(
            summary = "Send an available scooter to maintenance (operator, technician)",
            description = "HE-200: the operator or the technician noticed a problem in an available scooter. The"
                    + " scooter goes to maintenance, so that it is not booked, and a ticket is opened, with the"
                    + " given reason as its description (BR8). The ticket is due by the SLA of the"
                    + " time it is opened, at peak or off-peak (BR9).")
    @ApiResponse(
            responseCode = "201",
            description = "Scooter in maintenance and ticket opened; Location has the ticket's address")
    @ApiResponse(
            responseCode = "400",
            description = "Invalid body: no scooter code, or a reason that is missing, blank or too long")
    @ApiResponse(responseCode = "403", description = "Not an operator or a technician")
    @ApiResponse(responseCode = "404", description = "No scooter with this code")
    @ApiResponse(
            responseCode = "409",
            description = "The scooter is not available, or another change of it is in progress")
    public ResponseEntity<MaintenanceTicketResponse> send(@RequestBody SendToMaintenanceRequest request) {
        MaintenanceTicket ticket = sendToMaintenance.send(request.scooterCode(), request.reason());
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/maintenance-tickets/{id}")
                .buildAndExpand(ticket.id())
                .toUri();
        return ResponseEntity.created(location).body(MaintenanceTicketResponse.from(ticket));
    }

    /** The operator assigns a ticket to an active technician (HE-202). */
    @PatchMapping("/{id}")
    @PreAuthorize("hasRole('OPERATOR')")
    @Operation(
            summary = "Assign a maintenance ticket to a technician (operator)",
            description = "HE-202: the operator assigns an open or already assigned ticket to a technician, so that"
                    + " everyone knows who fixes the scooter. The ticket becomes ASSIGNED and keeps the technician."
                    + " The account must be an active account of the role TECHNICIAN, and a resolved ticket cannot"
                    + " be reassigned.")
    @ApiResponse(responseCode = "200", description = "The ticket, assigned to the technician")
    @ApiResponse(
            responseCode = "400",
            description = "The body does not name a technician (no technicianId, or it is not a number)")
    @ApiResponse(responseCode = "403", description = "Not an operator")
    @ApiResponse(responseCode = "404", description = "No ticket with this id")
    @ApiResponse(responseCode = "409", description = "The ticket is resolved and cannot be reassigned")
    @ApiResponse(responseCode = "422", description = "The account is not an active technician")
    public MaintenanceTicketResponse assign(
            @Parameter(description = "The id of the maintenance ticket") @PathVariable long id,
            @RequestBody AssignTechnicianRequest request) {
        return MaintenanceTicketResponse.from(assignTicket.assign(id, request.technicianId()));
    }

    /** The account of the technician to assign the ticket to. */
    public record AssignTechnicianRequest(
            @Schema(
                    description = "The id of the account of the technician: an active account of the role TECHNICIAN",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            long technicianId) {}
}
