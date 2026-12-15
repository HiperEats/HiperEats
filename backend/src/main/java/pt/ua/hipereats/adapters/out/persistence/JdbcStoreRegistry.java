package pt.ua.hipereats.adapters.out.persistence;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.StoreNameAlreadyUsedException;
import pt.ua.hipereats.application.port.out.StoreRegistry;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.NewStore;
import pt.ua.hipereats.domain.fleet.RegisteredStore;

/**
 * The stores the operator registers, in PostgreSQL (HE-859).
 *
 * <p>The name is unique whatever the case. The check and the insert run under a transaction-level
 * advisory lock, so that two registrations of the same name at once run one after the other and the
 * second sees the first. It is not a unique index: stores created before HE-859 (demo and test data)
 * may share a name, and an index would refuse the migration.
 */
@Component
class JdbcStoreRegistry implements StoreRegistry {

    /** The key of the advisory lock that serialises the registrations of stores. */
    private static final long REGISTRATION_LOCK = 859L;

    private final JdbcClient jdbc;

    JdbcStoreRegistry(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Runs in the caller's transaction, which holds the advisory lock until it ends. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public RegisteredStore add(NewStore store) {
        jdbc.sql("SELECT pg_advisory_xact_lock(:key)")
                .param("key", REGISTRATION_LOCK)
                .query()
                .listOfRows();
        boolean nameUsed = jdbc.sql("SELECT EXISTS (SELECT 1 FROM stores WHERE lower(name) = lower(:name))")
                .param("name", store.name())
                .query(Boolean.class)
                .single();
        if (nameUsed) {
            throw new StoreNameAlreadyUsedException(store.name());
        }
        long id = jdbc.sql("INSERT INTO stores (name, address, latitude, longitude, fleet_capacity)"
                        + " VALUES (:name, :address, :latitude, :longitude, :capacity) RETURNING id")
                .param("name", store.name())
                .param("address", store.address())
                .param("latitude", store.position().latitude())
                .param("longitude", store.position().longitude())
                .param("capacity", store.fleetCapacity())
                .query(Long.class)
                .single();
        return new RegisteredStore(id, store.name(), store.address(), store.position(), store.fleetCapacity());
    }

    @Override
    public Optional<RegisteredStore> find(long id) {
        return jdbc.sql("SELECT id, name, address, latitude, longitude, fleet_capacity FROM stores WHERE id = :id")
                .param("id", id)
                .query((row, number) -> {
                    Double latitude = row.getObject("latitude", Double.class);
                    Double longitude = row.getObject("longitude", Double.class);
                    return new RegisteredStore(
                            row.getLong("id"),
                            row.getString("name"),
                            row.getString("address"),
                            latitude == null ? null : new GeoPosition(latitude, longitude),
                            row.getInt("fleet_capacity"));
                })
                .optional();
    }
}
