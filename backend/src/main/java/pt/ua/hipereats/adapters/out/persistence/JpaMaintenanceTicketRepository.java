package pt.ua.hipereats.adapters.out.persistence;

import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.UnresolvedFaultQuery;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/** The maintenance tickets in PostgreSQL (HE-34). */
@Component
class JpaMaintenanceTicketRepository implements MaintenanceTicketRepository, UnresolvedFaultQuery {

    private final MaintenanceTicketJpaRepository tickets;

    JpaMaintenanceTicketRepository(MaintenanceTicketJpaRepository tickets) {
        this.tickets = tickets;
    }

    @Override
    public MaintenanceTicket save(MaintenanceTicket ticket) {
        return tickets.saveAndFlush(MaintenanceTicketEntity.from(ticket)).toDomain();
    }

    @Override
    public boolean hasUnresolvedTicket(String scooterCode, String faultCode) {
        return tickets.existsUnresolved(scooterCode, faultCode);
    }
}
