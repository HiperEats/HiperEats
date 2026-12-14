package pt.ua.hipereats.application;

import java.util.Optional;
import org.springframework.stereotype.Service;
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

    @Override
    public RegisteredStore register(NewStore store) {
        throw new UnsupportedOperationException("HE-859: not implemented yet");
    }

    @Override
    public Optional<RegisteredStore> findStore(long id) {
        throw new UnsupportedOperationException("HE-859: not implemented yet");
    }
}
