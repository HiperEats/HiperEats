package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.MaintenanceTicketRepository;
import pt.ua.hipereats.application.port.out.OpenTicketRepository;
import pt.ua.hipereats.application.port.out.TicketAtStore;
import pt.ua.hipereats.application.port.out.UnresolvedFaultQuery;
import pt.ua.hipereats.domain.maintenance.MaintenanceTicket;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

/** The maintenance tickets in PostgreSQL (HE-34, HE-62, HE-197, HE-202). */
@Component
class JpaMaintenanceTicketRepository
        implements MaintenanceTicketRepository, OpenTicketRepository, UnresolvedFaultQuery {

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
    public List<TicketAtStore> findNotResolved() {
        return tickets.findByStatusNot(TicketStatus.RESOLVED).stream()
                .map(row -> new TicketAtStore(
                        row.ticket().toDomain(), row.storeName(), row.technicianName(), row.scooterType()))
                .toList();
    }

    @Override
    public boolean hasUnresolvedTicket(String scooterCode, String faultCode) {
        return tickets.existsByScooterCodeAndFaultCodeAndStatusNot(scooterCode, faultCode, TicketStatus.RESOLVED);
    }
}
