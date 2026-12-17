package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.rules.RulesOfUse;

/** The chain manager and the admin read the rules of use (HE-483). */
public interface GetRulesOfUseUseCase {

    /** The rules in effect now: the last change, or the configured defaults if there was none. */
    RulesOfUse get();
}
