package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pt.ua.hipereats.domain.charge.ChargeStatus;

interface ChargeJpaRepository extends JpaRepository<ChargeEntity, Long> {

    /** Every charge with the scooter and the store of its use, the most recent first (HE-206). */
    @Query("select new pt.ua.hipereats.adapters.out.persistence.ChargeRow(c, sc.code, st.name)"
            + " from ChargeEntity c"
            + " join BookingEntity b on b.id = c.bookingId"
            + " join ScooterEntity sc on sc.code = b.scooterCode"
            + " join StoreEntity st on st.id = sc.storeId"
            + " order by c.createdAt desc, c.id desc")
    List<ChargeRow> findAllWithScooterAndStoreNewestFirst();

    List<ChargeEntity> findAllByStatusOrderByIdAsc(ChargeStatus status);
}
