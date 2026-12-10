package pt.ua.hipereats.adapters.in.web;

import org.springframework.web.bind.annotation.RestController;
import pt.ua.hipereats.application.port.in.SendToMaintenanceUseCase;

/** The maintenance tickets of the scooters (HE-200). */
@RestController
public class MaintenanceTicketController {

    public MaintenanceTicketController(SendToMaintenanceUseCase sendToMaintenance) {
        // HE-200: stub
    }
}
