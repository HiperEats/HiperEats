package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pt.ua.hipereats.domain.charge.ChargeStatus;

interface ChargeJpaRepository extends JpaRepository<ChargeEntity, Long> {

    /**
     * Every charge with its scooter and store, the most recent first (HE-206): those of the use of an overtime
     * charge, or of the maintenance ticket of a damage charge (HE-205, BR11).
     */
    @Query("select new pt.ua.hipereats.adapters.out.persistence.ChargeRow(c, sc.code, st.name)"
            + " from ChargeEntity c"
            + " left join BookingEntity b on b.id = c.bookingId"
            + " left join MaintenanceTicketEntity t on t.id = c.maintenanceTicketId"
            + " left join ScooterEntity sc on sc.code = coalesce(b.scooterCode, t.scooterCode)"
            + " left join StoreEntity st on st.id = sc.storeId"
            + " order by c.createdAt desc, c.id desc")
    List<ChargeRow> findAllWithScooterAndStoreNewestFirst();

    List<ChargeEntity> findAllByStatusOrderByIdAsc(ChargeStatus status);
}
