package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.SendToMaintenanceUseCase;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterNotFoundException;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.SlaRule;

/** An operator, or a technician, sends an available scooter to maintenance (HE-200). */
@Service
public class SendToMaintenanceService implements SendToMaintenanceUseCase {

    private final ScooterRepository scooters;
    private final MaintenanceTicketRepository tickets;
    private final SlaRule sla;
    private final Clock clock;

    public SendToMaintenanceService(
            ScooterRepository scooters, MaintenanceTicketRepository tickets, SlaRule sla, Clock clock) {
        this.scooters = scooters;
        this.tickets = tickets;
        this.sla = sla;
        this.clock = clock;
    }

    /**
     * The scooter stays locked until the transaction ends, so that another change of its state (a
     * booking, for example) cannot start from the state this one read.
     */
    @Override
    @Transactional
    public MaintenanceTicket send(String scooterCode, String reason) {
        Scooter scooter =
                scooters.findAndLock(scooterCode).orElseThrow(() -> new ScooterNotFoundException(scooterCode));
        scooters.update(scooter.sendToMaintenance(), scooter.state());
        Instant now = clock.instant();
        return tickets.save(MaintenanceTicket.reportedByOperator(scooterCode, reason, now, sla.deadlineFor(now)));
    }
}
