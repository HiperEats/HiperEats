package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.rules.RulesOfUse;

/** The chain manager changes the rules of use for every store (HE-483, BR5, BR8). */
public interface ChangeRulesOfUseUseCase {

    /** Makes these the rules in effect from now; returns them. */
    RulesOfUse change(RulesOfUse rules);
}
