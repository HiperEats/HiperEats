package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.ChangeRulesOfUseUseCase;
import pt.ua.hipereats.application.port.in.GetRulesOfUseUseCase;
import pt.ua.hipereats.application.port.out.RulesOfUseRepository;
import pt.ua.hipereats.domain.rules.RulesOfUse;

/**
 * The rules of use of the chain (HE-483): the reservation validity (BR5) and the low-battery alert level
 * (BR8). Until the chain manager changes them they are the configured defaults. Every change is kept with its
 * time, so that a reservation keeps the validity it was made with. Who may read or change them is decided by
 * the web adapter.
 */
public class RulesOfUseService implements GetRulesOfUseUseCase, ChangeRulesOfUseUseCase {

    private final RulesOfUseRepository repository;
    private final RulesOfUse defaults;
    private final Clock clock;

    public RulesOfUseService(RulesOfUseRepository repository, RulesOfUse defaults, Clock clock) {
        this.repository = repository;
        this.defaults = defaults;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public RulesOfUse get() {
        return inEffectAt(clock.instant());
    }

    @Override
    @Transactional
    public RulesOfUse change(RulesOfUse rules) {
        repository.save(rules, clock.instant());
        return rules;
    }

    /** The rules that were in effect at {@code moment}: the configured defaults before the first change. */
    @Transactional(readOnly = true)
    public RulesOfUse inEffectAt(Instant moment) {
        return repository.findInEffectAt(moment).orElse(defaults);
    }
}
