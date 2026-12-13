package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.out.UnlockCommandRepository;
import pt.ua.hipereats.domain.fleet.UnlockCommand;

/** The unlock commands sent to the scooters, in PostgreSQL (HE-196, BR12). */
@Component
class JdbcUnlockCommandRepository implements UnlockCommandRepository {

    private final JdbcClient jdbc;

    JdbcUnlockCommandRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void save(UnlockCommand command) {
        // HE-196: not implemented yet
    }

    @Override
    public Optional<UnlockCommand> find(String scooterCode, String commandId) {
        return Optional.empty();
    }

    @Override
    public List<UnlockCommand> findPending() {
        return List.of();
    }
}
