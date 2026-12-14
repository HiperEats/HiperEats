package pt.ua.hipereats.acceptance;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import pt.ua.hipereats.RecordingScooterCommandSender;
import pt.ua.hipereats.RecordingScooterCommandSender.Unlock;
import pt.ua.hipereats.TestClock;
import pt.ua.hipereats.application.port.in.AcknowledgeUnlockUseCase;
import pt.ua.hipereats.application.port.in.ResendUnlockCommandsUseCase;
import pt.ua.hipereats.application.port.out.UnlockCommandRepository;
import pt.ua.hipereats.domain.fleet.UnlockCommand;
import pt.ua.hipereats.domain.fleet.UnlockCommandStatus;

/**
 * The unlock command of a started use and its acknowledgement (HE-196, BR12). The resend job is off in
 * the tests: "seconds pass" moves the platform clock on and runs what the job runs every second.
 */
public class UnlockCommandSteps {

    private final SeeAvailableScootersSteps fleet;
    private final TestClock clock;
    private final RecordingScooterCommandSender sent;
    private final UnlockCommandRepository commands;
    private final AcknowledgeUnlockUseCase acknowledge;
    private final ResendUnlockCommandsUseCase resend;

    public UnlockCommandSteps(
            SeeAvailableScootersSteps fleet,
            TestClock clock,
            RecordingScooterCommandSender sent,
            UnlockCommandRepository commands,
            AcknowledgeUnlockUseCase acknowledge,
            ResendUnlockCommandsUseCase resend) {
        this.fleet = fleet;
        this.clock = clock;
        this.sent = sent;
        this.commands = commands;
        this.acknowledge = acknowledge;
        this.resend = resend;
    }

    private List<Unlock> sentTo(String featureCode) {
        return sent.unlockCommandsTo(fleet.code(featureCode));
    }

    /** The command of the use, as first sent to the scooter. */
    private Unlock firstSentTo(String featureCode) {
        List<Unlock> unlocks = sentTo(featureCode);
        assertThat(unlocks).as("an unlock command was sent to %s", featureCode).isNotEmpty();
        return unlocks.getFirst();
    }

    private UnlockCommandStatus statusOfTheCommandTo(String featureCode) {
        Unlock unlock = firstSentTo(featureCode);
        return commands.find(unlock.scooterCode(), unlock.commandId())
                .map(UnlockCommand::status)
                .orElseThrow(() -> new AssertionError("the unlock command to " + featureCode + " was not stored"));
    }

    @When("{bigdecimal} seconds pass with no acknowledgement")
    public void secondsPassWithNoAcknowledgement(BigDecimal seconds) {
        secondsPass(seconds);
    }

    @When("{bigdecimal} seconds pass")
    public void secondsPass(BigDecimal seconds) {
        clock.advance(Duration.ofMillis(seconds.movePointRight(3).longValueExact()));
        resend.resendDue();
    }

    @When("{string} acknowledges its unlock command")
    public void acknowledgesItsCommand(String featureCode) {
        Unlock unlock = firstSentTo(featureCode);
        acknowledge.acknowledge(unlock.scooterCode(), unlock.commandId());
    }

    @When("{string} acknowledges an unlock command with an unknown id")
    public void acknowledgesAnUnknownCommand(String featureCode) {
        acknowledge.acknowledge(fleet.code(featureCode), "not-a-command");
    }

    @Then("an unlock command with a new id is sent to {string}")
    public void anUnlockCommandWithANewIdIsSent(String featureCode) {
        assertThat(sentTo(featureCode)).singleElement().satisfies(unlock -> {
            assertThat(unlock.commandId()).isNotBlank();
            assertThat(unlock.sentAt()).isEqualTo(clock.instant());
        });
    }

    @Then("the unlock command to {string} waits for its acknowledgement")
    public void theCommandWaits(String featureCode) {
        assertThat(statusOfTheCommandTo(featureCode)).isEqualTo(UnlockCommandStatus.PENDING);
    }

    @Then("the unlock command to {string} is acknowledged")
    public void theCommandIsAcknowledged(String featureCode) {
        assertThat(statusOfTheCommandTo(featureCode)).isEqualTo(UnlockCommandStatus.ACKNOWLEDGED);
    }

    @Then("the unlock command to {string} is unacknowledged")
    public void theCommandIsUnacknowledged(String featureCode) {
        assertThat(statusOfTheCommandTo(featureCode)).isEqualTo(UnlockCommandStatus.UNACKNOWLEDGED);
    }

    @Then("the unlock command was sent to {string} {int} time(s), always with the same id")
    public void theCommandWasSent(String featureCode, int attempts) {
        assertThat(sentTo(featureCode))
                .hasSize(attempts)
                .extracting(Unlock::commandId)
                .containsOnly(firstSentTo(featureCode).commandId());
    }
}
