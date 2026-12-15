package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.out.StoreRegistry;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.NewStore;
import pt.ua.hipereats.domain.fleet.RegisteredStore;

/** The operator registers a store (HE-859); the uniqueness of the name under concurrency is in StoreRegistrationIT. */
class StoreRegistrationServiceTest {

    private static final GeoPosition AVEIRO = new GeoPosition(40.6405, -8.6538);

    /** Stores in memory, refusing a name already used whatever the case, as the persistence adapter does. */
    private static final class InMemoryStoreRegistry implements StoreRegistry {
        private final List<RegisteredStore> stored = new ArrayList<>();

        @Override
        public RegisteredStore add(NewStore store) {
            if (stored.stream().anyMatch(other -> other.name().equalsIgnoreCase(store.name()))) {
                throw new StoreNameAlreadyUsedException(store.name());
            }
            RegisteredStore registered = new RegisteredStore(
                    stored.size() + 1L, store.name(), store.address(), store.position(), store.fleetCapacity());
            stored.add(registered);
            return registered;
        }

        @Override
        public Optional<RegisteredStore> find(long id) {
            return stored.stream().filter(store -> store.id() == id).findFirst();
        }
    }

    private final InMemoryStoreRegistry registry = new InMemoryStoreRegistry();
    private final StoreRegistrationService service = new StoreRegistrationService(registry);

    @Test
    @Requirement("HE-859")
    void whenTheOperatorRegistersAStore_thenItIsStoredAndFoundByItsId() {
        RegisteredStore registered = service.register(new NewStore("Glicínias", "Rua Direita 10, Aveiro", AVEIRO, 12));

        assertThat(registered.name()).isEqualTo("Glicínias");
        assertThat(service.findStore(registered.id())).contains(registered);
    }

    @Test
    @Requirement("HE-859")
    void whenTheNameIsAlreadyUsed_thenTheStoreIsRefusedAndNotStored() {
        service.register(new NewStore("Glicínias", "Rua Direita 10, Aveiro", AVEIRO, 12));

        assertThatThrownBy(() -> service.register(new NewStore("GLICÍNIAS", "Avenida Central 1", AVEIRO, 5)))
                .isInstanceOf(StoreNameAlreadyUsedException.class);
        assertThat(registry.stored).hasSize(1);
    }

    @Test
    @Requirement("HE-859")
    void whenNoStoreHasTheId_thenNoneIsFound() {
        assertThat(service.findStore(404L)).isEmpty();
    }
}
