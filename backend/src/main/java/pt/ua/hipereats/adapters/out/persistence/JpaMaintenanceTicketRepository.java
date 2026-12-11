package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.UnresolvedFaultQuery;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;

/** The maintenance tickets in PostgreSQL (HE-34, HE-202). */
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
    public Optional<MaintenanceTicket> findById(long id) {
        return tickets.findById(id).map(MaintenanceTicketEntity::toDomain);
    }

    @Override
    public Optional<MaintenanceTicket> findAndLock(long id) {
        return tickets.findByIdForUpdate(id).map(MaintenanceTicketEntity::toDomain);
    }

    @Override
    public List<MaintenanceTicket> findAll() {
        return tickets.findAll(Sort.by("id")).stream()
                .map(MaintenanceTicketEntity::toDomain)
                .toList();
    }

    @Override
    public boolean hasUnresolvedTicket(String scooterCode, String faultCode) {
        return tickets.existsUnresolved(scooterCode, faultCode);
    }
}
