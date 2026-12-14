package pt.ua.hipereats.adapters.out.persistence;

import java.util.Optional;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.StoreRegistry;
import pt.ua.hipereats.domain.fleet.NewStore;
import pt.ua.hipereats.domain.fleet.RegisteredStore;

/** The stores the operator registers, in PostgreSQL (HE-859). */
@Component
class JdbcStoreRegistry implements StoreRegistry {

    @Override
    public RegisteredStore add(NewStore store) {
        throw new UnsupportedOperationException("HE-859: not implemented yet");
    }

    @Override
    public Optional<RegisteredStore> find(long id) {
        throw new UnsupportedOperationException("HE-859: not implemented yet");
    }
}
