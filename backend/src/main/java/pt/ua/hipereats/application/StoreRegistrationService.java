package pt.ua.hipereats.application;

import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.RegisterStoreUseCase;
import pt.ua.hipereats.application.port.in.StoreDetailsQuery;
import pt.ua.hipereats.application.port.out.StoreRegistry;
import pt.ua.hipereats.domain.fleet.NewStore;
import pt.ua.hipereats.domain.fleet.RegisteredStore;

/** The operator registers the stores of the chain (HE-859). */
@Service
public class StoreRegistrationService implements RegisterStoreUseCase, StoreDetailsQuery {

    private final StoreRegistry stores;

    public StoreRegistrationService(StoreRegistry stores) {
        this.stores = stores;
    }

    /** The store can then receive scooters up to its fleet capacity (BR13, HE-29). */
    @Override
    @Transactional
    public RegisteredStore register(NewStore store) {
        return stores.add(store);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RegisteredStore> findStore(long id) {
        return stores.find(id);
    }
}
