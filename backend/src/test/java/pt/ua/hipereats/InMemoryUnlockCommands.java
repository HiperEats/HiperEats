package pt.ua.hipereats;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import pt.ua.hipereats.application.port.out.UnlockCommandRepository;
import pt.ua.hipereats.domain.fleet.UnlockCommand;
import pt.ua.hipereats.domain.fleet.UnlockCommandStatus;

/** The unlock commands in memory, for the tests that run without a database (HE-196). */
public class InMemoryUnlockCommands implements UnlockCommandRepository {

    private final Map<String, UnlockCommand> byKey = new ConcurrentHashMap<>();

    private static String keyOf(String scooterCode, String commandId) {
        return scooterCode + "/" + commandId;
    }

    @Override
    public void save(UnlockCommand command) {
        byKey.put(keyOf(command.scooterCode(), command.commandId()), command);
    }

    @Override
    public Optional<UnlockCommand> find(String scooterCode, String commandId) {
        return Optional.ofNullable(byKey.get(keyOf(scooterCode, commandId)));
    }

    @Override
    public List<UnlockCommand> findPending() {
        return byKey.values().stream()
                .filter(command -> command.status() == UnlockCommandStatus.PENDING)
                .toList();
    }
}
