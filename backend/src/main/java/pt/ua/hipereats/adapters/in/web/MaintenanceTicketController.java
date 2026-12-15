package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.ua.hipereats.application.port.in.AssignTicketUseCase;
import pt.ua.hipereats.application.port.in.CloseTicketUseCase;
import pt.ua.hipereats.application.port.in.OpenTicketsQuery;
import pt.ua.hipereats.application.port.in.SendToMaintenanceUseCase;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.TicketDamage;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/**
 * REST resource of the maintenance tickets. An operator or a technician sees the open ones by deadline
 * (HE-62) and opens one by sending a scooter to maintenance (HE-200); only an operator assigns them
 * (HE-202); an operator closes any of them, and a technician closes one with no technician or one assigned
 * to them (HE-203).
 */
@RestController
@RequestMapping("/api/v1/maintenance-tickets")
@Tag(name = "Maintenance", description = "The maintenance tickets of the scooters")
public class MaintenanceTicketController {

    private final SendToMaintenanceUseCase sendToMaintenance;
    private final AssignTicketUseCase assignTicket;
    private final CloseTicketUseCase closeTicket;
    private final OpenTicketsQuery openTickets;

    public MaintenanceTicketController(
            SendToMaintenanceUseCase sendToMaintenance,
            AssignTicketUseCase assignTicket,
            CloseTicketUseCase closeTicket,
            OpenTicketsQuery openTickets) {
        this.sendToMaintenance = sendToMaintenance;
        this.assignTicket = assignTicket;
        this.closeTicket = closeTicket;
        this.openTickets = openTickets;
    }

    /**
     * The tickets still to be resolved: which to fix first (HE-62), which to assign (HE-202), and which the caller
     * can close (HE-203, closable).
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('OPERATOR', 'TECHNICIAN')")
    @Operation(
            summary = "List the open tickets by SLA deadline (operator, technician)",
            description =
                    "HE-62, HE-202: the tickets of every store that are not resolved, assigned or not, with the earliest"
                            + " SLA deadline first (BR9), so that the scooters closest to breaching the SLA are fixed"
                            + " first. slaStatus is AT_RISK from the configured warning time before the deadline (30"
                            + " minutes by default) and BREACHED once the deadline has passed (BR16). Each ticket"
                            + " has its scooter, its store, the reason and the technician it is assigned to, if any."
                            + " closable says whether the caller can close it now (HE-203).")
    @ApiResponse(responseCode = "200", description = "The open tickets, or an empty list when there are none")
    @ApiResponse(responseCode = "403", description = "Not an operator or a technician")
    public List<OpenTicketResponse> list(Authentication user) {
        return openTickets.openTickets(user.getName()).stream()
                .map(OpenTicketResponse::from)
                .toList();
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

    /**
     * Changes a ticket, by its body (HE-202, HE-203). {@code {"technicianId": n}} assigns it, and only an operator
     * does it. {@code {"status": "RESOLVED"}} closes it: an operator, or a technician while no technician is assigned or
     * the one assigned. Any
     * other body is refused.
     */
    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyRole('OPERATOR', 'TECHNICIAN')")
    @Operation(
            summary = "Assign or close a maintenance ticket (operator, technician)",
            description = "HE-202: an operator assigns an open or already assigned ticket to a technician, so that"
                    + " everyone knows who fixes the scooter. The account must be an active account of the role"
                    + " TECHNICIAN. HE-203: an operator closes a ticket, and a technician closes it while no technician is"
                    + " assigned to it or while it is assigned to them: the"
                    + " ticket becomes RESOLVED and its scooter goes from maintenance to available (BR11). A resolved"
                    + " ticket cannot be assigned or closed again. The body names one change: technicianId to assign,"
                    + " or status RESOLVED to close.")
    @ApiResponse(responseCode = "200", description = "The ticket, after the change")
    @ApiResponse(
            responseCode = "400",
            description = "The body names neither a technician nor RESOLVED, or both, or another status")
    @ApiResponse(
            responseCode = "403",
            description = "A technician assigns a ticket (only an operator does), or closes one assigned to another"
                    + " technician, or the caller is a courier")
    @ApiResponse(responseCode = "404", description = "No ticket with this id")
    @ApiResponse(responseCode = "409", description = "The ticket is resolved and cannot be reassigned or closed again")
    @ApiResponse(responseCode = "422", description = "The account is not an active technician")
    public MaintenanceTicketResponse update(
            @Parameter(description = "The id of the maintenance ticket") @PathVariable long id,
            @RequestBody UpdateTicketRequest request,
            Authentication user) {
        if (request.technicianId() != null && request.status() == null && request.damage() == null) {
            requireOperator(user);
            return MaintenanceTicketResponse.from(assignTicket.assign(id, request.technicianId()));
        }
        if (request.status() == TicketStatus.RESOLVED && request.technicianId() == null) {
            TicketDamage damage = request.damage() == null ? TicketDamage.NONE : request.damage();
            return MaintenanceTicketResponse.closed(closeTicket.close(id, user.getName(), damage));
        }
        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "The body names a technician to assign, or the status RESOLVED to close");
    }

    private static boolean isOperator(Authentication user) {
        return user.getAuthorities().stream().anyMatch(authority -> "ROLE_OPERATOR".equals(authority.getAuthority()));
    }

    private static void requireOperator(Authentication user) {
        if (!isOperator(user)) {
            throw new AccessDeniedException("Only an operator assigns a ticket");
        }
    }

    /**
     * The change of a ticket: the account of the technician to assign it to (HE-202), or RESOLVED to close it
     * (HE-203). The body names one of them.
     */
    public record UpdateTicketRequest(
            @Schema(
                    description = "HE-202: the id of the account of the technician, an active account of the role"
                            + " TECHNICIAN. Only an operator assigns. Send it alone, without status.",
                    requiredMode = Schema.RequiredMode.NOT_REQUIRED)
            Long technicianId,

            @Schema(
                    description = "HE-203: RESOLVED closes the ticket. Send it alone, without technicianId.",
                    allowableValues = {"RESOLVED"},
                    requiredMode = Schema.RequiredMode.NOT_REQUIRED)
            TicketStatus status,

            @Schema(
                    description = "HE-205, BR11: what the technician recorded about the scooter when closing it. NONE"
                            + " (the default) when it is not damaged; NEGLIGENCE for a scooter damaged by negligence,"
                            + " MISSING for a missing one. Both are charged to the chain at the contract value. Only"
                            + " with status RESOLVED.",
                    allowableValues = {"NONE", "NEGLIGENCE", "MISSING"},
                    requiredMode = Schema.RequiredMode.NOT_REQUIRED)
            TicketDamage damage) {}
}
