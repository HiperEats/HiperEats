package pt.ua.hipereats.adapters.out.persistence;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface RulesOfUseJpaRepository extends JpaRepository<RulesOfUseEntity, Long> {

    Optional<RulesOfUseEntity> findFirstByChangedAtLessThanEqualOrderByChangedAtDescIdDesc(Instant moment);
}
