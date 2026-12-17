package pt.ua.hipereats.adapters.out.persistence;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.PublicFeedRepository;
import pt.ua.hipereats.domain.fleet.GeoPosition;
import pt.ua.hipereats.domain.fleet.RegisteredStore;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.ScooterType;

/** What the public GBFS feed shows (HE-873), in PostgreSQL: one query for every located store and its scooters (with their codes). */
@Component
class JdbcPublicFeedRepository implements PublicFeedRepository {

    /**
     * One row for each store and each type and state of its scooters; a store with no scooters has one row with no
     * type and no state. Grouping by the id of the store is enough, because the other columns depend on it.
     */
    private static final String LOCATED_STORES_WITH_THEIR_SCOOTERS = """
            SELECT st.id, st.name, st.address, st.latitude, st.longitude, st.fleet_capacity,
                   sc.type, sc.state, array_agg(sc.code ORDER BY sc.code) AS codes
              FROM stores st
              LEFT JOIN scooters sc ON sc.store_id = st.id
             WHERE st.latitude IS NOT NULL AND st.longitude IS NOT NULL
             GROUP BY st.id, sc.type, sc.state
             ORDER BY st.name, st.id
            """;

    private final JdbcClient jdbc;

    JdbcPublicFeedRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<LocatedStore> locatedStoresWithTheirScooters() {
        List<Row> rows = jdbc.sql(LOCATED_STORES_WITH_THEIR_SCOOTERS)
                .query((rs, number) -> {
                    String type = rs.getString("type");
                    return new Row(
                            new RegisteredStore(
                                    rs.getLong("id"),
                                    rs.getString("name"),
                                    rs.getString("address"),
                                    new GeoPosition(rs.getDouble("latitude"), rs.getDouble("longitude")),
                                    rs.getInt("fleet_capacity")),
                            type == null
                                    ? null
                                    : new ScooterCount(
                                            ScooterType.valueOf(type),
                                            ScooterState.valueOf(rs.getString("state")),
                                            codesOf(rs.getArray("codes"))));
                })
                .list();
        Map<RegisteredStore, List<ScooterCount>> byStore = new LinkedHashMap<>();
        for (Row row : rows) {
            List<ScooterCount> counts = byStore.computeIfAbsent(row.store(), store -> new ArrayList<>());
            if (row.count() != null) {
                counts.add(row.count());
            }
        }
        return byStore.entrySet().stream()
                .map(entry -> new LocatedStore(entry.getKey(), List.copyOf(entry.getValue())))
                .toList();
    }

    private static List<String> codesOf(java.sql.Array codes) throws java.sql.SQLException {
        return List.of((String[]) codes.getArray());
    }

    /** One row of the query: a store and, unless it has no scooters, one type and state of them. */
    private record Row(RegisteredStore store, ScooterCount count) {}
}
