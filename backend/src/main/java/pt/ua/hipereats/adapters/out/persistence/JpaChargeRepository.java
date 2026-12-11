package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.domain.charge.Charge;
import pt.ua.hipereats.domain.charge.ChargeStatus;

/** The charges to the chain in PostgreSQL (HE-204). */
@Component
class JpaChargeRepository implements ChargeRepository {

    private final ChargeJpaRepository charges;

    JpaChargeRepository(ChargeJpaRepository charges) {
        this.charges = charges;
    }

    @Override
    public Charge save(Charge charge) {
        return charges.saveAndFlush(ChargeEntity.from(charge)).toDomain();
    }

    @Override
    public List<Charge> findAllNewestFirst() {
        return charges.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(ChargeEntity::toDomain)
                .toList();
    }

    @Override
    public List<Charge> findAllPending() {
        return charges.findAllByStatusOrderByIdAsc(ChargeStatus.PENDING).stream()
                .map(ChargeEntity::toDomain)
                .toList();
    }
}
