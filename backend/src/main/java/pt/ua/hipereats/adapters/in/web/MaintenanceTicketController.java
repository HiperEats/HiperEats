package pt.ua.hipereats.adapters.in.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.ua.hipereats.application.port.in.SendToMaintenanceUseCase;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/** The maintenance tickets of the scooters (HE-200). */
@RestController
@RequestMapping("/api/v1/maintenance-tickets")
@Tag(name = "Maintenance tickets", description = "The maintenance tickets of the scooters")
public class MaintenanceTicketController {

    private final SendToMaintenanceUseCase sendToMaintenance;

    public MaintenanceTicketController(SendToMaintenanceUseCase sendToMaintenance) {
        this.sendToMaintenance = sendToMaintenance;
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
}
