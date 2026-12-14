package pt.ua.hipereats.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pt.ua.hipereats.application.port.out.ScooterCommandSender;
import pt.ua.hipereats.application.port.out.UnlockCommandRepository;
import pt.ua.hipereats.domain.fleet.UnlockCommand;
import pt.ua.hipereats.domain.fleet.UnlockCommandStatus;
import pt.ua.hipereats.domain.fleet.UnlockRetryRule;

class UnlockCommandServiceTest {

    private static final Instant START = Instant.parse("2026-12-14T12:00:00Z");

    /** A command as the scooter receives it. */
    private record Sent(String scooterCode, String commandId, Instant sentAt) {}

    private final MovableClock clock = new MovableClock(START);
    private final List<Sent> sent = new ArrayList<>();
    private final InMemoryUnlockCommands commands = new InMemoryUnlockCommands();
    private final ScooterCommandSender sender =
            (scooterCode, commandId, sentAt) -> sent.add(new Sent(scooterCode, commandId, sentAt));
    private final UnlockCommandService service =
            new UnlockCommandService(commands, sender, new UnlockRetryRule(Duration.ofSeconds(10), 3), clock);

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a use start sends the scooter an unlock command with a new id, waiting for its acknowledgement")
    void whenAScooterIsUnlocked_thenANewCommandIsSentAndPending() {
        service.unlock("AV-01");

        assertThat(sent).hasSize(1);
        Sent command = sent.getFirst();
        assertThat(command.scooterCode()).isEqualTo("AV-01");
        assertThat(command.commandId()).isNotBlank();
        assertThat(command.sentAt()).isEqualTo(START);
        assertThat(commands.find("AV-01", command.commandId()))
                .get()
                .extracting(UnlockCommand::status, UnlockCommand::attempts)
                .containsExactly(UnlockCommandStatus.PENDING, 1);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: each use start sends a command with its own id")
    void whenTheScooterIsUnlockedTwice_thenEachCommandHasItsOwnId() {
        service.unlock("AV-01");
        service.unlock("AV-01");

        assertThat(sent).extracting(Sent::commandId).doesNotHaveDuplicates().hasSize(2);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledgement with the same id marks the command as acknowledged")
    void whenTheScooterAcknowledgesTheCommand_thenItIsAcknowledged() {
        String id = unlockAV01();

        service.acknowledge("AV-01", id);

        assertThat(commands.find("AV-01", id))
                .get()
                .extracting(UnlockCommand::status)
                .isEqualTo(UnlockCommandStatus.ACKNOWLEDGED);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledgement with an unknown id is ignored")
    void whenTheAcknowledgementHasAnUnknownId_thenTheCommandStaysPending() {
        String id = unlockAV01();

        service.acknowledge("AV-01", "not-a-command");

        assertThat(commands.find("AV-01", id))
                .get()
                .extracting(UnlockCommand::status)
                .isEqualTo(UnlockCommandStatus.PENDING);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledgement of another scooter does not acknowledge the command")
    void whenAnotherScooterAcknowledgesTheId_thenTheCommandStaysPending() {
        String id = unlockAV01();

        service.acknowledge("AV-02", id);

        assertThat(commands.find("AV-01", id))
                .get()
                .extracting(UnlockCommand::status)
                .isEqualTo(UnlockCommandStatus.PENDING);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: acknowledged at 9.9 s, the command is not resent")
    void whenTheAcknowledgementArrivesBeforeTenSeconds_thenTheCommandIsNotResent() {
        String id = unlockAV01();
        clock.advance(Duration.ofMillis(9_900));
        service.acknowledge("AV-01", id);

        clock.advance(Duration.ofSeconds(30));
        service.resendDue();

        assertThat(sent).hasSize(1);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: with no acknowledgement at 9.9 s, the command is not resent yet")
    void whenNinePointNineSecondsPassWithNoAcknowledgement_thenTheCommandIsNotResentYet() {
        unlockAV01();
        clock.advance(Duration.ofMillis(9_900));

        service.resendDue();

        assertThat(sent).hasSize(1);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: with no acknowledgement at 10 s, the command is sent again with the same id")
    void whenTenSecondsPassWithNoAcknowledgement_thenTheSameCommandIsResent() {
        String id = unlockAV01();
        clock.advance(Duration.ofSeconds(10));

        service.resendDue();

        assertThat(sent).hasSize(2);
        assertThat(sent.get(1)).isEqualTo(new Sent("AV-01", id, START.plusSeconds(10)));
        assertThat(commands.find("AV-01", id))
                .get()
                .extracting(UnlockCommand::attempts)
                .isEqualTo(2);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName(
            "BR12: after the third attempt with no acknowledgement, the command stays unacknowledged and is not sent a fourth time")
    void whenTheThirdAttemptGetsNoAcknowledgement_thenTheCommandIsUnacknowledged() {
        String id = unlockAV01();
        for (int tick = 0; tick < 3; tick++) {
            clock.advance(Duration.ofSeconds(10));
            service.resendDue();
        }

        clock.advance(Duration.ofSeconds(60));
        service.resendDue();

        assertThat(sent).hasSize(3).extracting(Sent::commandId).containsOnly(id);
        assertThat(commands.find("AV-01", id))
                .get()
                .extracting(UnlockCommand::status)
                .isEqualTo(UnlockCommandStatus.UNACKNOWLEDGED);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an unacknowledged command keeps when it was first sent, for the operator (HE-63)")
    void whenTheCommandIsGivenUp_thenItKeepsWhenItWasFirstSent() {
        String id = unlockAV01();
        for (int tick = 0; tick < 3; tick++) {
            clock.advance(Duration.ofSeconds(10));
            service.resendDue();
        }

        assertThat(commands.find("AV-01", id))
                .get()
                .extracting(UnlockCommand::firstSentAt)
                .isEqualTo(START);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName(
            "BR12: the wait for the acknowledgement restarts at each attempt: no third attempt 19.9 s after the first")
    void whenTheSecondAttemptIsStillWithinItsWait_thenThereIsNoThirdAttemptYet() {
        unlockAV01();
        clock.advance(Duration.ofSeconds(10));
        service.resendDue();

        clock.advance(Duration.ofMillis(9_900));
        service.resendDue();

        assertThat(sent).hasSize(2);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: the third attempt is sent 10 s after the second, with the same id")
    void whenTheSecondAttemptGetsNoAcknowledgement_thenTheThirdIsSentTenSecondsLater() {
        String id = unlockAV01();
        clock.advance(Duration.ofSeconds(10));
        service.resendDue();

        clock.advance(Duration.ofSeconds(10));
        service.resendDue();

        assertThat(sent).hasSize(3);
        assertThat(sent.get(2)).isEqualTo(new Sent("AV-01", id, START.plusSeconds(20)));
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledgement of the second attempt stops the resends")
    void whenTheSecondAttemptIsAcknowledged_thenThereIsNoThirdAttempt() {
        String id = unlockAV01();
        clock.advance(Duration.ofSeconds(10));
        service.resendDue();
        service.acknowledge("AV-01", id);

        clock.advance(Duration.ofSeconds(10));
        service.resendDue();

        assertThat(sent).hasSize(2);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: the commands of several scooters are resent each on its own, and an acknowledged one is not")
    void whenSeveralScootersArePending_thenEachUnacknowledgedOneIsResent() {
        String av01 = unlockAV01();
        service.unlock("AV-02");
        String av02 = sent.getLast().commandId();
        service.unlock("AV-03");
        String av03 = sent.getLast().commandId();
        service.acknowledge("AV-02", av02);
        clock.advance(Duration.ofSeconds(10));

        service.resendDue();

        assertThat(sent.subList(3, sent.size()))
                .extracting(Sent::scooterCode, Sent::commandId)
                .containsExactlyInAnyOrder(tuple("AV-01", av01), tuple("AV-03", av03));
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledgement never sends a command")
    void whenTheScooterAcknowledges_thenNothingIsSent() {
        String id = unlockAV01();

        service.acknowledge("AV-01", id);
        service.acknowledge("AV-01", id);

        assertThat(sent).hasSize(1);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a repeated acknowledgement leaves the command acknowledged")
    void whenTheAcknowledgementIsRepeated_thenTheCommandStaysAcknowledged() {
        String id = unlockAV01();
        service.acknowledge("AV-01", id);

        service.acknowledge("AV-01", id);

        assertThat(commands.find("AV-01", id))
                .get()
                .extracting(UnlockCommand::status, UnlockCommand::attempts)
                .containsExactly(UnlockCommandStatus.ACKNOWLEDGED, 1);
    }

    /**
     * Assumption (not in the specification): a scooter that acknowledges after the last attempt did
     * unlock, so the command is acknowledged and leaves the operator's list of HE-63.
     */
    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledgement after the last attempt marks the command as acknowledged")
    void whenTheAcknowledgementArrivesAfterGivingUp_thenTheCommandIsAcknowledged() {
        String id = unlockAV01();
        for (int tick = 0; tick < 3; tick++) {
            clock.advance(Duration.ofSeconds(10));
            service.resendDue();
        }

        service.acknowledge("AV-01", id);

        assertThat(commands.find("AV-01", id))
                .get()
                .extracting(UnlockCommand::status)
                .isEqualTo(UnlockCommandStatus.ACKNOWLEDGED);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: an acknowledgement handled while a resend is stored keeps the attempts of that resend")
    void whenAResendIsStoredWhileTheAcknowledgementIsHandled_thenItsAttemptsAreKept() {
        String id = unlockAV01();
        commands.freezeFind();
        clock.advance(Duration.ofSeconds(10));
        service.resendDue();

        service.acknowledge("AV-01", id);

        assertThat(commands.stored("AV-01", id))
                .extracting(UnlockCommand::status, UnlockCommand::attempts, UnlockCommand::lastSentAt)
                .containsExactly(UnlockCommandStatus.ACKNOWLEDGED, 2, START.plusSeconds(10));
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a command acknowledged while the resend job runs is not sent again")
    void whenTheAcknowledgementArrivesDuringTheResendJob_thenTheCommandIsNotSentAgain() {
        String id = unlockAV01();
        clock.advance(Duration.ofSeconds(10));
        commands.afterNextFindPending(() -> service.acknowledge("AV-01", id));

        service.resendDue();

        assertThat(sent).hasSize(1);
        assertThat(commands.stored("AV-01", id))
                .extracting(UnlockCommand::status, UnlockCommand::attempts)
                .containsExactly(UnlockCommandStatus.ACKNOWLEDGED, 1);
    }

    @Test
    @Requirement("HE-196")
    @DisplayName("BR12: a command acknowledged while the resend job gives it up stays acknowledged")
    void whenTheAcknowledgementArrivesWhileTheCommandIsGivenUp_thenItStaysAcknowledged() {
        String id = unlockAV01();
        for (int tick = 0; tick < 2; tick++) {
            clock.advance(Duration.ofSeconds(10));
            service.resendDue();
        }
        clock.advance(Duration.ofSeconds(10));
        commands.afterNextFindPending(() -> service.acknowledge("AV-01", id));

        service.resendDue();

        assertThat(commands.stored("AV-01", id))
                .extracting(UnlockCommand::status)
                .isEqualTo(UnlockCommandStatus.ACKNOWLEDGED);
    }

    /** Unlocks AV-01 and returns the id of its command. */
    private String unlockAV01() {
        service.unlock("AV-01");
        assertThat(sent).as("the unlock command was sent").isNotEmpty();
        return sent.getLast().commandId();
    }

    /**
     * The commands in memory. It can also play the two races of the MQTT thread and the resend job: a
     * read by {@link #find} that returns the commands as they were earlier, and an acknowledgement
     * handled right after {@link #findPending}.
     */
    private static final class InMemoryUnlockCommands implements UnlockCommandRepository {

        private final Map<String, UnlockCommand> byKey = new LinkedHashMap<>();
        private Map<String, UnlockCommand> staleForFind;
        private Runnable afterFindPending = () -> {};

        /** From now on, {@link #find} returns the commands as they are now. */
        void freezeFind() {
            staleForFind = new LinkedHashMap<>(byKey);
        }

        /** Runs {@code action} once, right after the next {@link #findPending}. */
        void afterNextFindPending(Runnable action) {
            afterFindPending = () -> {
                afterFindPending = () -> {};
                action.run();
            };
        }

        @Override
        public void save(UnlockCommand command) {
            byKey.put(command.scooterCode() + "/" + command.commandId(), command);
        }

        @Override
        public boolean saveIfPending(UnlockCommand command) {
            String key = command.scooterCode() + "/" + command.commandId();
            UnlockCommand current = byKey.get(key);
            if (current == null || current.status() != UnlockCommandStatus.PENDING) {
                return false;
            }
            byKey.put(key, command);
            return true;
        }

        @Override
        public boolean markAcknowledged(String scooterCode, String commandId) {
            String key = scooterCode + "/" + commandId;
            UnlockCommand current = byKey.get(key);
            if (current == null || current.status() == UnlockCommandStatus.ACKNOWLEDGED) {
                return false;
            }
            byKey.put(key, current.acknowledged());
            return true;
        }

        @Override
        public Optional<UnlockCommand> find(String scooterCode, String commandId) {
            Map<String, UnlockCommand> source = staleForFind == null ? byKey : staleForFind;
            return Optional.ofNullable(source.get(scooterCode + "/" + commandId));
        }

        /** The command as it is stored now, even while {@link #find} is frozen. */
        UnlockCommand stored(String scooterCode, String commandId) {
            return byKey.get(scooterCode + "/" + commandId);
        }

        @Override
        public List<UnlockCommand> findPending() {
            List<UnlockCommand> pending = byKey.values().stream()
                    .filter(command -> command.status() == UnlockCommandStatus.PENDING)
                    .toList();
            afterFindPending.run();
            return pending;
        }
    }

    private static final class MovableClock extends Clock {

        private Instant now;

        MovableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
