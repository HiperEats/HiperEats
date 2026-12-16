package pt.ua.hipereats;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/**
 * Arranges stores and scooters directly in the database, for the integration and acceptance tests.
 *
 * <p>All tests share one database, so every store is new and every scooter code is unique.
 *
 * <p>It writes SQL directly, so it fixes the schema that the HE-29 migration must create:
 * {@code stores(name, fleet_capacity)} returning a generated {@code id}, and
 * {@code scooters(code, type, state, store_id)}; and the one of HE-214:
 * {@code shifts(courier_id, starts_at, ends_at)}. Shifts are only ever loaded as data, never through
 * the API.
 */
public final class FleetTestData {

    private final JdbcClient jdbc;

    public FleetTestData(DataSource dataSource) {
        this.jdbc = JdbcClient.create(dataSource);
    }

    /** A scooter code that no other test uses, within the code format ([A-Za-z0-9-]{1,32}). */
    public static String uniqueCode() {
        return "T-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Creates a store with the given fleet capacity and returns its id. */
    public long createStore(int fleetCapacity) {
        return jdbc.sql("INSERT INTO stores (name, fleet_capacity) VALUES (:name, :capacity)" + " RETURNING id")
                .param("name", "Test store " + uniqueCode())
                .param("capacity", fleetCapacity)
                .query(Long.class)
                .single();
    }

    /** Creates a store with this name and fleet capacity and returns its id. */
    public long createStore(String name, int fleetCapacity) {
        return jdbc.sql("INSERT INTO stores (name, fleet_capacity) VALUES (:name, :capacity) RETURNING id")
                .param("name", name)
                .param("capacity", fleetCapacity)
                .query(Long.class)
                .single();
    }

    /** Registers the given number of standard scooters at the store, bypassing the API. */
    public void addScooters(long storeId, int count) {
        for (int i = 0; i < count; i++) {
            jdbc.sql("INSERT INTO scooters (code, type, state, store_id)"
                            + " VALUES (:code, 'STANDARD', 'INACTIVE', :storeId)")
                    .param("code", uniqueCode())
                    .param("storeId", storeId)
                    .update();
        }
    }

    /** Puts a scooter with this code, type and state at the store, bypassing the API. */
    public void addScooter(long storeId, String code, ScooterType type, ScooterState state) {
        jdbc.sql("INSERT INTO scooters (code, type, state, store_id)" + " VALUES (:code, :type, :state, :storeId)")
                .param("code", code)
                .param("type", type.name())
                .param("state", state.name())
                .param("storeId", storeId)
                .update();
    }

    /** Puts a standard scooter in the given state at the store, bypassing the API; returns its code. */
    public String addScooter(long storeId, ScooterState state) {
        String code = uniqueCode();
        jdbc.sql("INSERT INTO scooters (code, type, state, store_id)" + " VALUES (:code, 'STANDARD', :state, :storeId)")
                .param("code", code)
                .param("state", state.name())
                .param("storeId", storeId)
                .update();
        return code;
    }

    /**
     * A delivery order of the store at this distance, as if the order generator had sent it (HE-215); its
     * id, the {@code orderId} a courier sends.
     */
    public long addOrder(long storeId, String deliveryAddress, BigDecimal distanceKm, Instant createdAt) {
        return jdbc.sql("INSERT INTO delivery_orders"
                        + " (external_id, store_id, delivery_address, latitude, longitude, distance_km, created_at)"
                        + " VALUES (:externalId, :storeId, :address, 40.6405, -8.6538, :km, :createdAt) RETURNING id")
                .param("externalId", "test-" + UUID.randomUUID())
                .param("storeId", storeId)
                .param("address", deliveryAddress)
                .param("km", distanceKm)
                .param("createdAt", createdAt.atOffset(ZoneOffset.UTC))
                .query(Long.class)
                .single();
    }

    /**
     * A delivery order at this distance for the store of the scooter, or, when there is no such scooter,
     * for the store of the courier (HE-215): what the order generator would have sent for a delivery the
     * courier books that scooter for. Its id.
     */
    public long addOrderFor(String scooterCode, String courierEmail, BigDecimal distanceKm, Instant createdAt) {
        Long storeId = jdbc.sql("SELECT COALESCE("
                        + " (SELECT store_id FROM scooters WHERE code = :code),"
                        + " (SELECT store_id FROM user_accounts WHERE lower(email) = lower(:email)),"
                        + " (SELECT min(id) FROM stores))")
                .param("code", scooterCode)
                .param("email", courierEmail == null ? "" : courierEmail)
                .query(Long.class)
                .optional()
                .orElse(null);
        long store = storeId != null ? storeId : createStore(10);
        return addOrder(store, "Rua Direita 10, Aveiro", distanceKm, createdAt);
    }

    public ScooterState stateOf(String code) {
        return ScooterState.valueOf(jdbc.sql("SELECT state FROM scooters WHERE code = :code")
                .param("code", code)
                .query(String.class)
                .single());
    }

    public int countScootersWithCode(String code) {
        return jdbc.sql("SELECT count(*) FROM scooters WHERE code = :code")
                .param("code", code)
                .query(Integer.class)
                .single();
    }

    public int countScooters(long storeId) {
        return jdbc.sql("SELECT count(*) FROM scooters WHERE store_id = :storeId")
                .param("storeId", storeId)
                .query(Integer.class)
                .single();
    }

    /** Gives the courier a shift, bypassing the API (no endpoint creates shifts, HE-214). */
    public void addShift(long courierId, Instant startsAt, Instant endsAt) {
        jdbc.sql("INSERT INTO shifts (courier_id, starts_at, ends_at) VALUES (:courier, :start, :end)")
                .param("courier", courierId)
                .param("start", Timestamp.from(startsAt))
                .param("end", Timestamp.from(endsAt))
                .update();
    }

    public int countShifts(long courierId) {
        return jdbc.sql("SELECT count(*) FROM shifts WHERE courier_id = :courier")
                .param("courier", courierId)
                .query(Integer.class)
                .single();
    }
}
