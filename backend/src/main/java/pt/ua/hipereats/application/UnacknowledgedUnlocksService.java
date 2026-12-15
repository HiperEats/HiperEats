package pt.ua.hipereats.application;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.UnacknowledgedUnlocksQuery;
import pt.ua.hipereats.application.port.out.UnacknowledgedUnlock;
import pt.ua.hipereats.application.port.out.UnacknowledgedUnlockRepository;

/** The scooters the operator must check: their unlock command got no acknowledgement (HE-63, BR12). */
@Service
public class UnacknowledgedUnlocksService implements UnacknowledgedUnlocksQuery {

    private final UnacknowledgedUnlockRepository unlocks;

    public UnacknowledgedUnlocksService(UnacknowledgedUnlockRepository unlocks) {
        this.unlocks = unlocks;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UnacknowledgedUnlock> unacknowledgedUnlocks() {
        return unlocks.findUnacknowledged();
    }
}
