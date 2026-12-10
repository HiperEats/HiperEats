package pt.ua.hipereats.adapters.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface MaintenanceTicketJpaRepository extends JpaRepository<MaintenanceTicketEntity, Long> {

    /** Native, because the status RESOLVED comes to the domain with HE-202 and HE-203. */
    @Query(nativeQuery = true, value = """
            SELECT EXISTS (
                SELECT 1 FROM maintenance_tickets
                WHERE scooter_code = :scooterCode AND fault_code = :faultCode AND status <> 'RESOLVED')
            """)
    boolean existsUnresolved(@Param("scooterCode") String scooterCode, @Param("faultCode") String faultCode);
}
