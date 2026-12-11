package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.AssignTicketUseCase;
import pt.ua.hipereats.application.port.in.MaintenanceTicketQuery;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.TicketReason;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/** REST resource of the maintenance tickets. Only an operator assigns them (HE-202). */
@RestController
@RequestMapping("/api/v1/maintenance-tickets")
@Tag(name = "Maintenance", description = "The maintenance tickets of the scooters")
public class MaintenanceTicketController {

    private final AssignTicketUseCase assignTicket;
    private final MaintenanceTicketQuery tickets;

    public MaintenanceTicketController(AssignTicketUseCase assignTicket, MaintenanceTicketQuery tickets) {
        this.assignTicket = assignTicket;
        this.tickets = tickets;
    }

    /** Every ticket, so that the operator can choose which one to assign (HE-202). */
    @GetMapping
    @PreAuthorize("hasRole('OPERATOR')")
    @Operation(
            summary = "List the maintenance tickets (operator)",
            description = "HE-202: every ticket, in order of id, with its status and the technician it is assigned to,"
                    + " if any.")
    @ApiResponse(responseCode = "200", description = "The tickets, in order of id")
    @ApiResponse(responseCode = "403", description = "Not an operator")
    public List<MaintenanceTicketResponse> list() {
        return tickets.listTickets().stream()
                .map(MaintenanceTicketResponse::from)
                .toList();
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

    public record MaintenanceTicketResponse(
            Long id, String scooterCode, TicketReason reason, TicketStatus status, Long technicianId) {

        static MaintenanceTicketResponse from(MaintenanceTicket ticket) {
            return new MaintenanceTicketResponse(
                    ticket.id(), ticket.scooterCode(), ticket.reason(), ticket.status(), ticket.technicianId());
        }
    }
}
