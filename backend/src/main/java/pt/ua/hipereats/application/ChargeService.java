package pt.ua.hipereats.application;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.ListChargesUseCase;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.domain.charge.Charge;

/** Lists the charges to the chain (HE-204). Who may list them is decided by the web adapter. */
@Service
public class ChargeService implements ListChargesUseCase {

    private final ChargeRepository charges;

    public ChargeService(ChargeRepository charges) {
        this.charges = charges;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Charge> listCharges() {
        return charges.findAllNewestFirst();
    }
}
