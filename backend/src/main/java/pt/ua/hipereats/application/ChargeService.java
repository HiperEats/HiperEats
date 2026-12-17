package pt.ua.hipereats.application;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.ChargeListing;
import pt.ua.hipereats.application.port.in.ListChargesUseCase;
import pt.ua.hipereats.application.port.out.ChargeRepository;

/** Lists the charges to the chain (HE-204, HE-206). Who may list them is decided by the web adapter. */
@Service
public class ChargeService implements ListChargesUseCase {

    private final ChargeRepository charges;

    public ChargeService(ChargeRepository charges) {
        this.charges = charges;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChargeListing> listCharges() {
        return charges.findAllNewestFirst().stream()
                .map(stored -> new ChargeListing(stored.charge(), stored.scooterCode(), stored.storeName()))
                .toList();
    }
}
