package pt.ua.hipereats.adapters.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.UsageReportRepository;
import pt.ua.hipereats.domain.report.TicketTimes;
import pt.ua.hipereats.domain.report.UseTime;

/**
 * The uses and tickets of a store in PostgreSQL, for its KPIs (HE-484). Read with SQL, not JPA: only a few
 * columns of many rows are needed, and the store of a use or ticket is the store of its scooter.
 */
@Component
class JdbcUsageReportRepository implements UsageReportRepository {

    private final JdbcClient jdbc;

    JdbcUsageReportRepository(DataSource dataSource) {
        this.jdbc = JdbcClient.create(dataSource);
    }

    @Override
    public int fleetSize(long storeId) {
        return jdbc.sql("SELECT count(*) FROM scooters WHERE store_id = :store AND state <> 'RETIRED'")
                .param("store", storeId)
                .query(Integer.class)
                .single();
    }

    @Override
    public List<UseTime> usesOfStore(long storeId, Instant from, Instant to) {
        return jdbc.sql("""
                        SELECT b.started_at, b.ended_at
                        FROM bookings b JOIN scooters s ON s.code = b.scooter_code
                        WHERE s.store_id = :store
                          AND b.started_at IS NOT NULL
                          AND b.started_at < :to
                          AND (b.ended_at IS NULL OR b.ended_at > :from)
                        """)
                .param("store", storeId)
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .query((row, n) -> new UseTime(instant(row, "started_at"), instant(row, "ended_at")))
                .list();
    }

    @Override
    public List<TicketTimes> ticketsOfStore(long storeId, Instant from, Instant to) {
        return jdbc.sql("""
                        SELECT t.opened_at, t.due_at, t.resolved_at
                        FROM maintenance_tickets t JOIN scooters s ON s.code = t.scooter_code
                        WHERE s.store_id = :store
                          AND ((t.due_at >= :from AND t.due_at < :to)
                            OR (t.resolved_at >= :from AND t.resolved_at < :to))
                        """)
                .param("store", storeId)
                .param("from", Timestamp.from(from))
                .param("to", Timestamp.from(to))
                .query((row, n) ->
                        new TicketTimes(instant(row, "opened_at"), instant(row, "due_at"), instant(row, "resolved_at")))
                .list();
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
}
