package pt.ua.hipereats.adapters.out.persistence;

import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.RulesOfUseRepository;
import pt.ua.hipereats.domain.rules.RulesOfUse;

/** The changes of the rules of use in PostgreSQL (HE-483). */
@Component
class JpaRulesOfUseRepository implements RulesOfUseRepository {

    private final RulesOfUseJpaRepository rules;

    JpaRulesOfUseRepository(RulesOfUseJpaRepository rules) {
        this.rules = rules;
    }

    @Override
    public Optional<RulesOfUse> findInEffectAt(Instant moment) {
        return rules.findFirstByChangedAtLessThanEqualOrderByChangedAtDescIdDesc(moment)
                .map(RulesOfUseEntity::toDomain);
    }

    @Override
    public void save(RulesOfUse change, Instant changedAt) {
        rules.save(RulesOfUseEntity.from(change, changedAt));
    }
}
