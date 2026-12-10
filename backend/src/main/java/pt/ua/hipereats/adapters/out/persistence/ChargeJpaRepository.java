package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface ChargeJpaRepository extends JpaRepository<ChargeEntity, Long> {

    List<ChargeEntity> findAllByOrderByCreatedAtDescIdDesc();
}
