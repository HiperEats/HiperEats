package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/** Inbound port: an operator, or a technician, sends an available scooter to maintenance (HE-200). */
public interface SendToMaintenanceUseCase {

    /**
     * Sends the scooter to maintenance and opens a ticket with its SLA deadline (BR8, BR9).
     *
     * @param reason the problem, as the operator wrote it
     * @return the ticket, stored
     * @throws pt.ua.hipereats.domain.fleet.ScooterNotFoundException           unknown scooter
     * @throws pt.ua.hipereats.domain.fleet.ScooterStateChangeRefusedException not available
     */
    MaintenanceTicket send(String scooterCode, String reason);
}
