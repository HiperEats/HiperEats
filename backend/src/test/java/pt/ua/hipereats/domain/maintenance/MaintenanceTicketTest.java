package pt.ua.hipereats.domain.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

class MaintenanceTicketTest {

    private static final Instant NOW = Instant.parse("2026-12-09T19:40:00Z");
    private static final Instant DUE = Instant.parse("2026-12-09T21:40:00Z");

    @Test
    @Requirement("HE-34")
    void whenAUseEndsWithLowBattery_thenAnOpenTicketForLowBatteryIsOpened() {
        MaintenanceTicket ticket = MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L);

        assertThat(ticket.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(ticket.reason()).isEqualTo(TicketReason.LOW_BATTERY);
        assertThat(ticket.faultCode()).isNull();
        assertThat(ticket.openedAt()).isEqualTo(NOW);
        assertThat(ticket.bookingId()).isEqualTo(7L);
    }

    @Test
    @Requirement("HE-34")
    void whenAUseEndsAfterAFault_thenAnOpenTicketKeepsTheFault() {
        MaintenanceTicket ticket = MaintenanceTicket.fault("AV-01", "BRAKE", NOW, DUE, 7L);

        assertThat(ticket.reason()).isEqualTo(TicketReason.FAULT);
        assertThat(ticket.faultCode()).isEqualTo("BRAKE");
    }

    @Test
    @Requirement("HE-34")
    void whenAFaultTicketHasNoFaultCode_thenItIsRefused() {
        assertThatThrownBy(() -> new MaintenanceTicket(
                        null, "AV-01", TicketReason.FAULT, null, null, TicketStatus.OPEN, NOW, DUE, 7L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-202")
    void whenAnOpenTicketIsAssigned_thenItIsAssignedToTheTechnician() {
        MaintenanceTicket ticket =
                MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L).withId(5L);

        MaintenanceTicket assigned = ticket.assignTo(42L);

        assertThat(assigned.id()).isEqualTo(5L);
        assertThat(assigned.status()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(assigned.technicianId()).isEqualTo(42L);
    }

    @Test
    @Requirement("HE-202")
    void whenAnOperatorsReportIsAssigned_thenItKeepsItsDescriptionAndDeadline() {
        MaintenanceTicket ticket = MaintenanceTicket.reportedByOperator("AV-01", "Brake lever is loose", NOW, DUE)
                .withId(5L);

        MaintenanceTicket assigned = ticket.assignTo(42L);

        assertThat(assigned.description()).isEqualTo("Brake lever is loose");
        assertThat(assigned.dueAt()).isEqualTo(DUE);
    }

    @Test
    @Requirement("HE-202")
    void whenAnAssignedTicketIsAssignedToAnotherTechnician_thenTheNewTechnicianHasIt() {
        MaintenanceTicket ticket = new MaintenanceTicket(
                5L, "AV-01", TicketReason.LOW_BATTERY, null, null, TicketStatus.ASSIGNED, NOW, DUE, 7L, 42L);

        assertThat(ticket.assignTo(43L).technicianId()).isEqualTo(43L);
    }

    @Test
    @Requirement("HE-202")
    void whenAResolvedTicketIsAssigned_thenItIsRefused() {
        MaintenanceTicket ticket = new MaintenanceTicket(
                5L, "AV-01", TicketReason.LOW_BATTERY, null, null, TicketStatus.RESOLVED, NOW, DUE, 7L, null);

        assertThatThrownBy(() -> ticket.assignTo(42L)).isInstanceOf(TicketAlreadyResolvedException.class);
    }

    @Test
    @Requirement("HE-202")
    void whenAnOpenTicketHasATechnician_thenItIsRefused() {
        assertThatThrownBy(() -> new MaintenanceTicket(
                        5L, "AV-01", TicketReason.LOW_BATTERY, null, null, TicketStatus.OPEN, NOW, DUE, 7L, 42L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-202")
    void whenAnAssignedTicketHasNoTechnician_thenItIsRefused() {
        assertThatThrownBy(() -> new MaintenanceTicket(
                        5L, "AV-01", TicketReason.LOW_BATTERY, null, null, TicketStatus.ASSIGNED, NOW, DUE, 7L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: a ticket for low battery keeps its deadline")
    void whenATicketForLowBatteryIsOpened_thenItKeepsItsDeadline() {
        MaintenanceTicket ticket = MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L);

        assertThat(ticket.dueAt()).isEqualTo(DUE);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: a ticket for a fault keeps its deadline")
    void whenATicketForAFaultIsOpened_thenItKeepsItsDeadline() {
        MaintenanceTicket ticket = MaintenanceTicket.fault("AV-01", "BRAKE", NOW, DUE, 7L);

        assertThat(ticket.dueAt()).isEqualTo(DUE);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: a ticket keeps its deadline when it gets its id")
    void whenATicketGetsItsId_thenItKeepsItsDeadline() {
        MaintenanceTicket ticket = new MaintenanceTicket(
                null, "AV-01", TicketReason.LOW_BATTERY, null, null, TicketStatus.OPEN, NOW, DUE, 7L, null);

        assertThat(ticket.withId(3L).dueAt()).isEqualTo(DUE);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: a ticket without a deadline is refused")
    void whenATicketHasNoDeadline_thenItIsRefused() {
        assertThatThrownBy(() -> new MaintenanceTicket(
                        null, "AV-01", TicketReason.LOW_BATTERY, null, null, TicketStatus.OPEN, NOW, null, 7L, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("dueAt");
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR8: an operator's report opens a ticket with what the operator wrote, and no fault code or booking")
    void whenAnOperatorReportsAProblem_thenAnOpenTicketKeepsWhatTheOperatorWrote() {
        MaintenanceTicket ticket = MaintenanceTicket.reportedByOperator("AV-01", "Brake lever is loose", NOW, DUE);

        assertThat(ticket)
                .isEqualTo(new MaintenanceTicket(
                        null,
                        "AV-01",
                        TicketReason.OPERATOR_REPORT,
                        null,
                        "Brake lever is loose",
                        TicketStatus.OPEN,
                        NOW,
                        DUE,
                        null,
                        null));
    }

    @Test
    @Requirement("HE-200")
    void whenATicketGetsItsId_thenItKeepsItsDescription() {
        MaintenanceTicket ticket = ticket(TicketReason.OPERATOR_REPORT, null, "Brake lever is loose");

        assertThat(ticket.withId(3L).description()).isEqualTo("Brake lever is loose");
    }

    @Test
    @Requirement("HE-200")
    void whenTheDescriptionHasTheMaximumLength_thenItIsAccepted() {
        String longest = "x".repeat(500);

        MaintenanceTicket ticket = MaintenanceTicket.reportedByOperator("AV-01", longest, NOW, DUE);

        assertThat(ticket.description()).isEqualTo(longest);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: a ticket keeps its deadline and its description when it is assigned")
    void whenATicketIsAssigned_thenItKeepsItsDeadlineAndItsDescription() {
        MaintenanceTicket ticket = MaintenanceTicket.reportedByOperator("AV-01", "Brake lever is loose", NOW, DUE)
                .withId(3L)
                .assignTo(42L);

        assertThat(ticket.dueAt()).isEqualTo(DUE);
        assertThat(ticket.description()).isEqualTo("Brake lever is loose");
    }

    private static Stream<String> invalidDescriptions() {
        return Stream.of(null, "", "   ", "x".repeat(501));
    }

    @ParameterizedTest
    @Requirement("HE-200")
    @MethodSource("invalidDescriptions")
    void whenAnOperatorReportHasNoValidDescription_thenItIsRefused(String description) {
        assertThatThrownBy(() -> ticket(TicketReason.OPERATOR_REPORT, null, description))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @Requirement("HE-200")
    @CsvSource({"LOW_BATTERY,", "FAULT, BRAKE"})
    void whenATicketOfAnotherReasonHasADescription_thenItIsRefused(TicketReason reason, String faultCode) {
        assertThatThrownBy(() -> ticket(reason, faultCode, "Brake lever is loose"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR9: a ticket closed exactly at its deadline is not breached")
    void whenATicketIsClosedAtItsDeadline_thenItIsNotClosedAfterDeadline() {
        MaintenanceTicket closed =
                MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L).resolve(DUE, TicketDamage.NONE);

        assertThat(closed.isClosedAfterDeadline()).isFalse();
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR9: a ticket closed one second after its deadline is breached")
    void whenATicketIsClosedOneSecondAfterItsDeadline_thenItIsClosedAfterDeadline() {
        MaintenanceTicket closed =
                MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L).resolve(DUE.plusSeconds(1), TicketDamage.NONE);

        assertThat(closed.isClosedAfterDeadline()).isTrue();
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR9: a ticket closed one second before its deadline is not breached")
    void whenATicketIsClosedOneSecondBeforeItsDeadline_thenItIsNotClosedAfterDeadline() {
        MaintenanceTicket closed =
                MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L).resolve(DUE.minusSeconds(1), TicketDamage.NONE);

        assertThat(closed.isClosedAfterDeadline()).isFalse();
    }

    private static UserAccount account(long id, Role role, boolean active) {
        return new UserAccount(id, id + "@example.test", role, active, active ? null : NOW);
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR11: an active operator can close a ticket assigned to a technician")
    void whenTheActorIsAnActiveOperator_thenAnyTicketIsClosableByThem() {
        MaintenanceTicket assigned =
                MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L).assignTo(22L);

        assertThat(assigned.isClosableBy(account(1L, Role.OPERATOR, true))).isTrue();
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR11: an active technician can close a ticket with no technician")
    void whenTheTicketHasNoTechnician_thenAnActiveTechnicianCanClose() {
        MaintenanceTicket open = MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L);

        assertThat(open.isClosableBy(account(21L, Role.TECHNICIAN, true))).isTrue();
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR11: a technician can close a ticket assigned to them")
    void whenTheTicketIsAssignedToTheTechnician_thenTheTechnicianCanClose() {
        MaintenanceTicket own =
                MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L).assignTo(21L);

        assertThat(own.isClosableBy(account(21L, Role.TECHNICIAN, true))).isTrue();
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR11: a technician cannot close a ticket assigned to another technician")
    void whenTheTicketIsAssignedToAnotherTechnician_thenTheTechnicianCannotClose() {
        MaintenanceTicket others =
                MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L).assignTo(22L);

        assertThat(others.isClosableBy(account(21L, Role.TECHNICIAN, true))).isFalse();
    }

    @Test
    @Requirement("HE-203")
    @DisplayName("BR11: an inactive account and a courier cannot close any ticket")
    void whenTheActorIsInactiveOrACourier_thenTheTicketIsNotClosableByThem() {
        MaintenanceTicket open = MaintenanceTicket.lowBattery("AV-01", NOW, DUE, 7L);

        assertThat(open.isClosableBy(account(1L, Role.OPERATOR, false))).isFalse();
        assertThat(open.isClosableBy(account(21L, Role.TECHNICIAN, false))).isFalse();
        assertThat(open.isClosableBy(account(31L, Role.COURIER, true))).isFalse();
    }

    private static MaintenanceTicket ticket(TicketReason reason, String faultCode, String description) {
        return new MaintenanceTicket(
                null, "AV-01", reason, faultCode, description, TicketStatus.OPEN, NOW, DUE, null, null);
    }
}
