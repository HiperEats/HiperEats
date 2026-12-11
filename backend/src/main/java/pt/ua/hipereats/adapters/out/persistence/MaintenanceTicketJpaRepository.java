package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

interface MaintenanceTicketJpaRepository extends JpaRepository<MaintenanceTicketEntity, Long> {

    /** How long a change of a ticket waits for another change of the same ticket, in milliseconds. */
    String LOCK_TIMEOUT_MS = "3000";

    /** {@code SELECT ... FOR UPDATE} on the ticket row (HE-202). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = LOCK_TIMEOUT_MS))
    @Query("select t from MaintenanceTicketEntity t where t.id = :id")
    Optional<MaintenanceTicketEntity> findByIdForUpdate(@Param("id") long id);

    /** Whether the scooter has a ticket for this fault that is not resolved yet (HE-197). */
    @Query(nativeQuery = true, value = """
            SELECT EXISTS (
                SELECT 1 FROM maintenance_tickets
                WHERE scooter_code = :scooterCode AND fault_code = :faultCode AND status <> 'RESOLVED')
            """)
    boolean existsUnresolved(@Param("scooterCode") String scooterCode, @Param("faultCode") String faultCode);
}
