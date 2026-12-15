package pt.ua.hipereats.adapters.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.UnacknowledgedUnlock;
import pt.ua.hipereats.application.port.out.UnacknowledgedUnlockRepository;
import pt.ua.hipereats.application.port.out.UnlockCommandRepository;
import pt.ua.hipereats.domain.fleet.UnlockCommand;
import pt.ua.hipereats.domain.fleet.UnlockCommandStatus;

/**
 * The unlock commands sent to the scooters, in PostgreSQL (HE-196, BR12).
 *
 * <p>The acknowledgement arrives on the MQTT thread while the resend job runs on its own: a save never
 * changes a command already acknowledged, so a resend or a give-up read before the acknowledgement
 * cannot undo it. One statement, so that this holds without a lock.
 */
@Component
class JdbcUnlockCommandRepository implements UnlockCommandRepository, UnacknowledgedUnlockRepository {

    private static final String COLUMNS = "scooter_code, command_id, first_sent_at, last_sent_at, attempts, status";

    private final JdbcClient jdbc;

    JdbcUnlockCommandRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(UnlockCommand command) {
        jdbc.sql("INSERT INTO unlock_commands (" + COLUMNS + ")"
                        + " VALUES (:scooter, :id, :first, :last, :attempts, :status)"
                        + " ON CONFLICT (scooter_code, command_id) DO UPDATE"
                        + " SET last_sent_at = excluded.last_sent_at, attempts = excluded.attempts,"
                        + " status = excluded.status"
                        + " WHERE unlock_commands.status <> 'ACKNOWLEDGED'")
                .param("scooter", command.scooterCode())
                .param("id", command.commandId())
                .param("first", atUtc(command.firstSentAt()))
                .param("last", atUtc(command.lastSentAt()))
                .param("attempts", command.attempts())
                .param("status", command.status().name())
                .update();
    }

    @Override
    public boolean saveIfPending(UnlockCommand command) {
        return jdbc.sql("UPDATE unlock_commands SET last_sent_at = :last, attempts = :attempts, status = :status"
                                + " WHERE scooter_code = :scooter AND command_id = :id AND status = 'PENDING'")
                        .param("scooter", command.scooterCode())
                        .param("id", command.commandId())
                        .param("last", atUtc(command.lastSentAt()))
                        .param("attempts", command.attempts())
                        .param("status", command.status().name())
                        .update()
                > 0;
    }

    @Override
    public boolean markAcknowledged(String scooterCode, String commandId) {
        // Only the status: a resend stored after the acknowledgement was read keeps its attempts.
        return jdbc.sql("UPDATE unlock_commands SET status = 'ACKNOWLEDGED'"
                                + " WHERE scooter_code = :scooter AND command_id = :id AND status <> 'ACKNOWLEDGED'")
                        .param("scooter", scooterCode)
                        .param("id", commandId)
                        .update()
                > 0;
    }

    @Override
    public Optional<UnlockCommand> find(String scooterCode, String commandId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM unlock_commands"
                        + " WHERE scooter_code = :scooter AND command_id = :id")
                .param("scooter", scooterCode)
                .param("id", commandId)
                .query(JdbcUnlockCommandRepository::toCommand)
                .optional();
    }

    @Override
    public List<UnlockCommand> findPending() {
        return jdbc.sql("SELECT " + COLUMNS + " FROM unlock_commands WHERE status = 'PENDING' ORDER BY last_sent_at")
                .query(JdbcUnlockCommandRepository::toCommand)
                .list();
    }

    @Override
    public List<UnacknowledgedUnlock> findUnacknowledged() {
        // A scooter is listed when its latest command is unacknowledged (HE-63): an unacknowledged command
        // with no newer one for the same scooter. Only the unacknowledged rows are read (status index), and the
        // check for a newer command uses the primary key (scooter, command). Ties are ordered by code, byte by byte, so
        // that the
        // order never depends on the locale.
        return jdbc.sql("SELECT command.scooter_code, scooters.store_id, stores.name, command.first_sent_at"
                        + " FROM unlock_commands command"
                        + " JOIN scooters ON scooters.code = command.scooter_code"
                        + " JOIN stores ON stores.id = scooters.store_id"
                        + " WHERE command.status = 'UNACKNOWLEDGED'"
                        + " AND NOT EXISTS (SELECT 1 FROM unlock_commands newer"
                        + "                 WHERE newer.scooter_code = command.scooter_code"
                        + "                 AND (newer.first_sent_at, newer.command_id)"
                        + "                     > (command.first_sent_at, command.command_id))"
                        + " ORDER BY command.first_sent_at, command.scooter_code COLLATE \"C\"")
                .query((row, number) -> new UnacknowledgedUnlock(
                        row.getString("scooter_code"),
                        row.getLong("store_id"),
                        row.getString("name"),
                        row.getObject("first_sent_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    private static OffsetDateTime atUtc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static UnlockCommand toCommand(ResultSet row, int number) throws SQLException {
        return new UnlockCommand(
                row.getString("command_id"),
                row.getString("scooter_code"),
                row.getObject("first_sent_at", OffsetDateTime.class).toInstant(),
                row.getObject("last_sent_at", OffsetDateTime.class).toInstant(),
                row.getInt("attempts"),
                UnlockCommandStatus.valueOf(row.getString("status")));
    }
}
