package pt.ua.hipereats.adapters.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import pt.ua.hipereats.FleetTestData;
import pt.ua.hipereats.IntegrationTest;
import pt.ua.hipereats.application.port.out.UnlockCommandRepository;
import pt.ua.hipereats.domain.fleet.ScooterState;
import pt.ua.hipereats.domain.fleet.UnlockCommand;
import pt.ua.hipereats.domain.fleet.UnlockCommandStatus;

/** The unlock commands on the real PostgreSQL, created by the Flyway migration (HE-196, BR12). */
@IntegrationTest
class JdbcUnlockCommandRepositoryIT {

    private static final Instant SENT_AT = Instant.parse("2026-12-14T12:00:00Z");

    @Autowired
    private UnlockCommandRepository commands;

    private String scooter;

    @BeforeEach
    void aScooterInUse(@Autowired DataSource dataSource) {
        FleetTestData data = new FleetTestData(dataSource);
        scooter = data.addScooter(data.createStore(10), ScooterState.IN_USE);
    }

    private UnlockCommand pendingOf(String commandId) {
        return UnlockCommand.sent(commandId, scooter, SENT_AT);
    }

    private long pendingOfThisScooter() {
        return commands.findPending().stream()
                .filter(command -> command.scooterCode().equals(scooter))
                .count();
    }

    @Test
    @Requirement("HE-196")
    void whenACommandIsSaved_thenItIsFoundByScooterAndId() {
        UnlockCommand command = pendingOf("cmd-1");

        commands.save(command);

        assertThat(commands.find(scooter, "cmd-1")).contains(command);
    }

    @Test
    @Requirement("HE-196")
    void whenTheIdIsOfAnotherScooter_thenNothingIsFound() {
        commands.save(pendingOf("cmd-1"));

        assertThat(commands.find("another-scooter", "cmd-1")).isEmpty();
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a resend is stored with its attempts and the time of its last attempt")
    void whenACommandIsResent_thenItsAttemptsAndLastSendAreStored() {
        UnlockCommand command = pendingOf("cmd-1");
        commands.save(command);
        UnlockCommand resent = command.resentAt(SENT_AT.plusSeconds(10));

        commands.save(resent);

        assertThat(commands.find(scooter, "cmd-1")).contains(resent);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: only the commands waiting for their acknowledgement are pending")
    void whenCommandsAreAcknowledgedOrGivenUp_thenOnlyTheOthersArePending() {
        commands.save(pendingOf("cmd-1"));
        commands.save(pendingOf("cmd-2").acknowledged());
        commands.save(pendingOf("cmd-3").unacknowledged());

        assertThat(pendingOfThisScooter()).isEqualTo(1);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledged command stays acknowledged when a resend under way is saved after it")
    void whenAStaleResendIsSavedAfterTheAcknowledgement_thenTheCommandStaysAcknowledged() {
        UnlockCommand command = pendingOf("cmd-1");
        commands.save(command);
        commands.save(command.acknowledged());

        commands.save(command.resentAt(SENT_AT.plusSeconds(10)));

        assertThat(commands.find(scooter, "cmd-1"))
                .get()
                .extracting(UnlockCommand::status, UnlockCommand::attempts)
                .containsExactly(UnlockCommandStatus.ACKNOWLEDGED, 1);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledged command stays acknowledged when a give-up under way is saved after it")
    void whenAStaleGiveUpIsSavedAfterTheAcknowledgement_thenTheCommandStaysAcknowledged() {
        UnlockCommand command = pendingOf("cmd-1");
        commands.save(command);
        commands.save(command.acknowledged());

        commands.save(command.unacknowledged());

        assertThat(commands.find(scooter, "cmd-1"))
                .get()
                .extracting(UnlockCommand::status)
                .isEqualTo(UnlockCommandStatus.ACKNOWLEDGED);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a command given up is acknowledged when the scooter answers late")
    void whenAnUnacknowledgedCommandIsAcknowledged_thenItIsStoredAsAcknowledged() {
        UnlockCommand command = pendingOf("cmd-1").unacknowledged();
        commands.save(command);

        commands.save(command.acknowledged());

        assertThat(commands.find(scooter, "cmd-1"))
                .get()
                .extracting(UnlockCommand::status)
                .isEqualTo(UnlockCommandStatus.ACKNOWLEDGED);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledgement changes only the status, so a resend stored before it keeps its attempts")
    void whenACommandIsMarkedAcknowledged_thenOnlyItsStatusChanges() {
        UnlockCommand resent = pendingOf("cmd-1").resentAt(SENT_AT.plusSeconds(10));
        commands.save(resent);

        boolean changed = commands.markAcknowledged(scooter, "cmd-1");

        assertThat(changed).isTrue();
        assertThat(commands.find(scooter, "cmd-1")).contains(resent.acknowledged());
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a repeated acknowledgement changes nothing")
    void whenACommandIsMarkedAcknowledgedTwice_thenTheSecondChangesNothing() {
        commands.save(pendingOf("cmd-1"));
        commands.markAcknowledged(scooter, "cmd-1");

        assertThat(commands.markAcknowledged(scooter, "cmd-1")).isFalse();
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledgement of an unknown command changes nothing")
    void whenAnUnknownCommandIsMarkedAcknowledged_thenNothingChanges() {
        assertThat(commands.markAcknowledged(scooter, "not-a-command")).isFalse();
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a command given up is acknowledged when the scooter answers late")
    void whenAnUnacknowledgedCommandIsMarkedAcknowledged_thenItIsAcknowledged() {
        commands.save(pendingOf("cmd-1").unacknowledged());

        assertThat(commands.markAcknowledged(scooter, "cmd-1")).isTrue();
        assertThat(commands.find(scooter, "cmd-1"))
                .get()
                .extracting(UnlockCommand::status)
                .isEqualTo(UnlockCommandStatus.ACKNOWLEDGED);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a resend of a pending command is stored")
    void whenAPendingCommandIsResent_thenTheResendIsStored() {
        UnlockCommand command = pendingOf("cmd-1");
        commands.save(command);
        UnlockCommand resent = command.resentAt(SENT_AT.plusSeconds(10));

        assertThat(commands.saveIfPending(resent)).isTrue();
        assertThat(commands.find(scooter, "cmd-1")).contains(resent);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a resend read before the acknowledgement is not stored after it")
    void whenAnAcknowledgedCommandIsResent_thenNothingIsStored() {
        UnlockCommand command = pendingOf("cmd-1");
        commands.save(command);
        commands.markAcknowledged(scooter, "cmd-1");

        boolean stored = commands.saveIfPending(command.resentAt(SENT_AT.plusSeconds(10)));

        assertThat(stored).isFalse();
        assertThat(commands.find(scooter, "cmd-1")).contains(command.acknowledged());
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a give-up read before the acknowledgement is not stored after it")
    void whenAnAcknowledgedCommandIsGivenUp_thenNothingIsStored() {
        UnlockCommand command = pendingOf("cmd-1");
        commands.save(command);
        commands.markAcknowledged(scooter, "cmd-1");

        assertThat(commands.saveIfPending(command.unacknowledged())).isFalse();
    }
}
