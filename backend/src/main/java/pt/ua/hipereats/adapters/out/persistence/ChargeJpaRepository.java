package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import pt.ua.hipereats.domain.charge.ChargeStatus;

interface ChargeJpaRepository extends JpaRepository<ChargeEntity, Long> {

    List<ChargeEntity> findAllByOrderByCreatedAtDescIdDesc();

    List<ChargeEntity> findAllByStatusOrderByIdAsc(ChargeStatus status);
}
