package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

interface MaintenanceTicketJpaRepository extends JpaRepository<MaintenanceTicketEntity, Long> {

    /** The tickets in another status, with their store and technician, read in one query (HE-62). */
    @Query("select new pt.ua.hipereats.adapters.out.persistence.TicketRow(t, s.name, coalesce(a.name, a.email))"
            + " from MaintenanceTicketEntity t"
            + " join ScooterEntity c on c.code = t.scooterCode"
            + " join StoreEntity s on s.id = c.storeId"
            + " left join UserAccountEntity a on a.id = t.technicianId"
            + " where t.status <> :status")
    List<TicketRow> findByStatusNot(@Param("status") TicketStatus status);
}
