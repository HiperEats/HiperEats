package pt.ua.hipereats.application.port.out;

import java.time.Instant;
import java.util.Optional;
import pt.ua.hipereats.domain.rules.RulesOfUse;

/** The rules of use the chain manager set, with the time of each change (HE-483). */
public interface RulesOfUseRepository {

    /** The rules in effect at {@code moment}: those of the last change up to then; empty if there was none. */
    Optional<RulesOfUse> findInEffectAt(Instant moment);

    /** Stores a change of the rules, in effect from {@code changedAt}. */
    void save(RulesOfUse rules, Instant changedAt);
}
