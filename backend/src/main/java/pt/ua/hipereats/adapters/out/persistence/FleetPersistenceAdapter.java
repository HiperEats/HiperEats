package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.ScooterRepository;
import pt.ua.hipereats.application.port.out.StoreLocation;
import pt.ua.hipereats.application.port.out.StoreLocationRepository;
import pt.ua.hipereats.application.port.out.StoreRepository;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.Scooter;
import pt.ua.hipereats.domain.fleet.ScooterCodeAlreadyUsedException;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.Store;
import pt.ua.hipereats.domain.fleet.StoreSummary;

/** Stores and scooters in PostgreSQL, through JPA. */
@Component
class FleetPersistenceAdapter implements StoreRepository, ScooterRepository, StoreLocationRepository {

    /** Unique constraint on {@code scooters.code}, named in the migration. */
    static final String UNIQUE_CODE_CONSTRAINT = "scooters_code_unique";

    private final StoreJpaRepository stores;
    private final ScooterJpaRepository scooters;

    FleetPersistenceAdapter(StoreJpaRepository stores, ScooterJpaRepository scooters) {
        this.stores = stores;
        this.scooters = scooters;
    }

    /**
     * Locks the store row first and counts its scooters in a second statement. In PostgreSQL's
     * default isolation (read committed) each statement sees what was committed before it started,
     * so the count includes a scooter that a registration which held the lock just committed.
     */
    @Override
    public Optional<Store> findAndLock(long storeId) {
        return stores.findByIdForUpdate(storeId)
                .map(store -> new Store(
                        store.getId(), store.getFleetCapacity(), Math.toIntExact(scooters.countByStoreId(storeId))));
    }

    @Override
    public boolean exists(long storeId) {
        return stores.existsById(storeId);
    }

    @Override
    public List<StoreSummary> listAll() {
        return stores.findAllByOrderByName().stream()
                .map(store -> new StoreSummary(store.getId(), store.getName()))
                .toList();
    }

    @Override
    public List<StoreLocation> findLocated() {
        return stores.findAll().stream()
                .filter(store -> store.getLatitude() != null && store.getLongitude() != null)
                .map(store -> new StoreLocation(
                        store.getId(), store.getName(), new GeoPosition(store.getLatitude(), store.getLongitude())))
                .toList();
    }

    @Override
    public void add(Scooter scooter) {
        try {
            scooters.saveAndFlush(ScooterEntity.from(scooter));
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && UNIQUE_CODE_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName())) {
                throw new ScooterCodeAlreadyUsedException(scooter.code());
            }
            throw e;
        }
    }

    @Override
    public Optional<Scooter> findByCode(String code) {
        // The operator may type the code in any case (HE-1465): the exact code wins, else any case.
        return scooters.findByCode(code)
                .or(() -> scooters.findByCodeIgnoreCase(code).stream().findFirst())
                .map(ScooterEntity::toScooter);
    }

    @Override
    public List<Scooter> findByStore(long storeId) {
        return scooters.findByStoreId(storeId).stream()
                .map(ScooterEntity::toScooter)
                .toList();
    }

    @Override
    public List<Scooter> findByStoreAndState(long storeId, ScooterState state) {
        return scooters.findByStoreIdAndState(storeId, state).stream()
                .map(ScooterEntity::toScooter)
                .toList();
    }

    @Override
    public Optional<Scooter> findAndLock(String code) {
        return scooters.findByCodeForUpdate(code).map(ScooterEntity::toScooter);
    }

    @Override
    public void update(Scooter scooter, ScooterState from) {
        int changed = scooters.updateState(scooter.code(), from, scooter.state());
        if (changed != 1) {
            throw new OptimisticLockingFailureException(
                    "Scooter " + scooter.code() + " is no longer " + from + "; its state was not changed");
        }
    }
}
