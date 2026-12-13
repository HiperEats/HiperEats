package pt.ua.hipereats.application;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.port.in.AcknowledgeUnlockUseCase;
import pt.ua.hipereats.application.port.in.ResendUnlockCommandsUseCase;
import pt.ua.hipereats.application.port.in.UnlockScooterUseCase;
import pt.ua.hipereats.application.port.out.ScooterCommandSender;
import pt.ua.hipereats.application.port.out.UnlockCommandRepository;
import pt.ua.hipereats.domain.fleet.UnlockCommand;
import pt.ua.hipereats.domain.fleet.UnlockCommandStatus;
import pt.ua.hipereats.domain.fleet.UnlockRetryRule;

/**
 * The unlock commands of BR12: sent, acknowledged, and sent again until acknowledged (HE-196).
 *
 * <p>A command is stored before it is sent, so that an acknowledgement arriving at once finds it. A
 * scooter that acknowledges after the last attempt did unlock: the command is then acknowledged and
 * leaves the operator's list (HE-63). This is an assumption: the specification does not say it.
 */
@Service
public class UnlockCommandService
        implements UnlockScooterUseCase, AcknowledgeUnlockUseCase, ResendUnlockCommandsUseCase {

    private static final Logger log = LoggerFactory.getLogger(UnlockCommandService.class);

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
        Instant now = clock.instant();
        UnlockCommand command = UnlockCommand.sent(UUID.randomUUID().toString(), scooterCode, now);
        commands.save(command);
        sender.unlock(scooterCode, command.commandId(), now);
    }

    @Override
    public void acknowledge(String scooterCode, String commandId) {
        commands.find(scooterCode, commandId)
                .filter(command -> command.status() != UnlockCommandStatus.ACKNOWLEDGED)
                .ifPresentOrElse(
                        command -> commands.save(command.acknowledged()),
                        () -> log.debug("Acknowledgement of {} by {} ignored", commandId, scooterCode));
    }

    @Override
    public void resendDue() {
        Instant now = clock.instant();
        for (UnlockCommand command : commands.findPending()) {
            switch (rule.next(command, now)) {
                case RESEND -> {
                    commands.save(command.resentAt(now));
                    sender.unlock(command.scooterCode(), command.commandId(), now);
                }
                case GIVE_UP -> {
                    commands.save(command.unacknowledged());
                    log.warn(
                            "Unlock command {} to {} unacknowledged after {} attempts",
                            command.commandId(),
                            command.scooterCode(),
                            command.attempts());
                }
                case WAIT -> {
                    // still within its wait
                }
            }
        }
    }
}
