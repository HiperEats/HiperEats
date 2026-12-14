package pt.ua.hipereats.adapters.out.persistence;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.UsageReportRepository;
import pt.ua.hipereats.domain.report.TicketTimes;
import pt.ua.hipereats.domain.report.UseTime;

/**
 * The uses and tickets of the stores in PostgreSQL, for their KPIs (HE-484). Read with SQL, not JPA: only a few
 * columns of many rows are needed, and the store of a use or ticket is the store of its scooter. Each method reads
 * every store in one query, so a report costs three queries whatever the number of stores.
 */
@Component
class JdbcUsageReportRepository implements UsageReportRepository {

    private final JdbcClient jdbc;

    JdbcUsageReportRepository(DataSource dataSource) {
        this.jdbc = JdbcClient.create(dataSource);
    }

    @Override
    public Map<Long, Integer> fleetSizeByStore(Instant from, Instant to) {
        return jdbc
                .sql("""
                        SELECT s.store_id, count(*) AS scooters
                        FROM scooters s
                        WHERE s.state <> 'RETIRED'
                           OR EXISTS (SELECT 1 FROM bookings b
                                      WHERE b.scooter_code = s.code
                                        AND b.started_at IS NOT NULL
                                        AND b.started_at < :to
                                        AND (b.ended_at IS NULL OR b.ended_at > :from))
                        GROUP BY s.store_id
                        """)
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .query((row, n) -> Map.entry(row.getLong("store_id"), row.getInt("scooters")))
                .list()
                .stream()
                .collect(toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    @Override
    public Map<Long, List<UseTime>> usesByStore(Instant from, Instant to) {
        return byStore(jdbc.sql("""
                        SELECT s.store_id, b.started_at, b.ended_at
                        FROM bookings b JOIN scooters s ON s.code = b.scooter_code
                        WHERE b.started_at IS NOT NULL
                          AND b.started_at < :to
                          AND (b.ended_at IS NULL OR b.ended_at > :from)
                        """)
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .query((row, n) -> Map.entry(
                        row.getLong("store_id"), new UseTime(instant(row, "started_at"), instant(row, "ended_at"))))
                .list());
    }

    @Override
    public Map<Long, List<TicketTimes>> ticketsByStore(Instant from, Instant to) {
        return byStore(jdbc.sql("""
                        SELECT s.store_id, t.opened_at, t.due_at, t.resolved_at
                        FROM maintenance_tickets t JOIN scooters s ON s.code = t.scooter_code
                        WHERE (t.due_at >= :from AND t.due_at < :to)
                           OR (t.resolved_at >= :from AND t.resolved_at < :to)
                        """)
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .query((row, n) -> Map.entry(
                        row.getLong("store_id"),
                        new TicketTimes(
                                instant(row, "opened_at"), instant(row, "due_at"), instant(row, "resolved_at"))))
                .list());
    }

    private static <T> Map<Long, List<T>> byStore(List<Map.Entry<Long, T>> rows) {
        return rows.stream().collect(groupingBy(Map.Entry::getKey, mapping(Map.Entry::getValue, toList())));
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
