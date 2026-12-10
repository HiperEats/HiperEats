package pt.ua.hipereats.domain.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
        assertThatThrownBy(() ->
                        new MaintenanceTicket(null, "AV-01", TicketReason.FAULT, null, TicketStatus.OPEN, NOW, DUE, 7L))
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
        MaintenanceTicket ticket =
                new MaintenanceTicket(null, "AV-01", TicketReason.LOW_BATTERY, null, TicketStatus.OPEN, NOW, DUE, 7L);

        assertThat(ticket.withId(3L).dueAt()).isEqualTo(DUE);
    }

    @Test
    @Requirement("HE-200")
    @DisplayName("BR9: a ticket without a deadline is refused")
    void whenATicketHasNoDeadline_thenItIsRefused() {
        assertThatThrownBy(() -> new MaintenanceTicket(
                        null, "AV-01", TicketReason.LOW_BATTERY, null, TicketStatus.OPEN, NOW, null, 7L))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("dueAt");
    }
}
