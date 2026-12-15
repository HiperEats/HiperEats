package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.out.RulesOfUseRepository;
import pt.ua.hipereats.domain.rules.RulesOfUse;

/** HE-483: the rules of use are the configured ones until the chain manager changes them. */
class RulesOfUseServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");
    private static final RulesOfUse DEFAULTS = new RulesOfUse(15, 15);

    /** Keeps every change with its time, like the database does. */
    private static final class InMemoryRulesOfUse implements RulesOfUseRepository {
        private record Change(Instant at, RulesOfUse rules) {}

        private final List<Change> changes = new ArrayList<>();

        @Override
        public Optional<RulesOfUse> findInEffectAt(Instant moment) {
            return changes.stream()
                    .filter(change -> !change.at().isAfter(moment))
                    .reduce((older, newer) -> newer)
                    .map(Change::rules);
        }

        @Override
        public void save(RulesOfUse rules, Instant changedAt) {
            changes.add(new Change(changedAt, rules));
        }
    }

    private final InMemoryRulesOfUse repository = new InMemoryRulesOfUse();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final RulesOfUseService service = new RulesOfUseService(repository, DEFAULTS, clock);

    @Test
    @Requirement("HE-483")
    void whenNothingWasChanged_thenTheRulesAreTheConfiguredDefaults() {
        assertThat(service.get()).isEqualTo(new RulesOfUse(15, 15));
    }

    @Test
    @Requirement("HE-483")
    void whenTheChainManagerChangesTheRules_thenTheNewRulesAreTheCurrentOnes() {
        RulesOfUse changed = service.change(new RulesOfUse(10, 20));

        assertThat(changed).isEqualTo(new RulesOfUse(10, 20));
        assertThat(service.get()).isEqualTo(new RulesOfUse(10, 20));
    }

    @Test
    @Requirement("HE-483")
    void whenTheRulesAreChangedTwice_thenTheLastChangeIsTheCurrentOne() {
        service.change(new RulesOfUse(10, 20));
        service.change(new RulesOfUse(30, 25));

        assertThat(service.get()).isEqualTo(new RulesOfUse(30, 25));
    }

    @Test
    @Requirement("HE-483")
    void whenAMomentIsBeforeTheChange_thenTheRulesOfThatMomentAreTheOldOnes() {
        service.change(new RulesOfUse(10, 20));

        assertThat(service.inEffectAt(NOW.minusSeconds(1))).isEqualTo(new RulesOfUse(15, 15));
        assertThat(service.inEffectAt(NOW)).isEqualTo(new RulesOfUse(10, 20));
    }
}
