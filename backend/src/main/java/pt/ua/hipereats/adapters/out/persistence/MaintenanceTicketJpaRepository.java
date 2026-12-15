package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import pt.ua.hipereats.domain.maintenance.TicketStatus;

interface MaintenanceTicketJpaRepository extends JpaRepository<MaintenanceTicketEntity, Long> {

    /** How long a change of a ticket waits for another change of the same ticket, in milliseconds. */
    String LOCK_TIMEOUT_MS = "3000";

    /** {@code SELECT ... FOR UPDATE} on the ticket row (HE-202). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = LOCK_TIMEOUT_MS))
    @Query("select t from MaintenanceTicketEntity t where t.id = :id")
    Optional<MaintenanceTicketEntity> findByIdForUpdate(@Param("id") long id);

    /** The tickets in another status, with their store and technician, read in one query (HE-62). */
    @Query("select new pt.ua.hipereats.adapters.out.persistence.TicketRow(t, s.name, coalesce(a.name, a.email), c.type)"
            + " from MaintenanceTicketEntity t"
            + " join ScooterEntity c on c.code = t.scooterCode"
            + " join StoreEntity s on s.id = c.storeId"
            + " left join UserAccountEntity a on a.id = t.technicianId"
            + " where t.status <> :status")
    List<TicketRow> findByStatusNot(@Param("status") TicketStatus status);

    /** Whether the scooter has a ticket for this fault in another status, e.g. not resolved (HE-197). */
    boolean existsByScooterCodeAndFaultCodeAndStatusNot(String scooterCode, String faultCode, TicketStatus status);
}
