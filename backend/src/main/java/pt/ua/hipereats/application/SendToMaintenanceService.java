package pt.ua.hipereats.application;

import java.time.Clock;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.port.in.SendToMaintenanceUseCase;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.SlaRule;

/** An operator, or a technician, sends an available scooter to maintenance (HE-200). */
@Service
public class SendToMaintenanceService implements SendToMaintenanceUseCase {

    public SendToMaintenanceService(
            ScooterRepository scooters, MaintenanceTicketRepository tickets, SlaRule sla, Clock clock) {
        // HE-200: stub
    }

    @Override
    public MaintenanceTicket send(String scooterCode, String reason) {
        return null; // HE-200: stub
    }
}
