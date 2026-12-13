package pt.ua.hipereats.application;

import java.time.Clock;
import pt.ua.hipereats.application.port.in.AcknowledgeUnlockUseCase;
import pt.ua.hipereats.application.port.in.ResendUnlockCommandsUseCase;
import pt.ua.hipereats.application.port.in.UnlockScooterUseCase;
import pt.ua.hipereats.application.port.out.ScooterCommandSender;
import pt.ua.hipereats.application.port.out.UnlockCommandRepository;
import pt.ua.hipereats.domain.fleet.UnlockRetryRule;

/** The unlock commands of BR12: sent, acknowledged, and sent again until acknowledged (HE-196). */
public class UnlockCommandService
        implements UnlockScooterUseCase, AcknowledgeUnlockUseCase, ResendUnlockCommandsUseCase {

    private final UnlockCommandRepository commands;
    private final ScooterCommandSender sender;
    private final UnlockRetryRule rule;
    private final Clock clock;

    public UnlockCommandService(
            UnlockCommandRepository commands, ScooterCommandSender sender, UnlockRetryRule rule, Clock clock) {
        this.commands = commands;
        this.sender = sender;
        this.rule = rule;
        this.clock = clock;
    }

    @Override
    public void unlock(String scooterCode) {
        // HE-196: not implemented yet
    }

    @Override
    public void acknowledge(String scooterCode, String commandId) {
        // HE-196: not implemented yet
    }

    @Override
    public void resendDue() {
        // HE-196: not implemented yet
    }
}
