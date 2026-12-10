package pt.ua.hipereats.domain.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class MaintenanceTicketTest {

    private static final Instant NOW = Instant.parse("2026-12-09T19:40:00Z");

    @Test
    @Requirement("HE-34")
    void whenAUseEndsWithLowBattery_thenAnOpenTicketForLowBatteryIsOpened() {
        MaintenanceTicket ticket = MaintenanceTicket.lowBattery("AV-01", NOW, 7L);

        assertThat(ticket.status()).isEqualTo(TicketStatus.OPEN);
        assertThat(ticket.reason()).isEqualTo(TicketReason.LOW_BATTERY);
        assertThat(ticket.faultCode()).isNull();
        assertThat(ticket.openedAt()).isEqualTo(NOW);
        assertThat(ticket.bookingId()).isEqualTo(7L);
    }

    @Test
    @Requirement("HE-34")
    void whenAUseEndsAfterAFault_thenAnOpenTicketKeepsTheFault() {
        MaintenanceTicket ticket = MaintenanceTicket.fault("AV-01", "BRAKE", NOW, 7L);

        assertThat(ticket.reason()).isEqualTo(TicketReason.FAULT);
        assertThat(ticket.faultCode()).isEqualTo("BRAKE");
    }

    @Test
    @Requirement("HE-34")
    void whenAFaultTicketHasNoFaultCode_thenItIsRefused() {
        assertThatThrownBy(() -> new MaintenanceTicket(
                        null, "AV-01", TicketReason.FAULT, null, TicketStatus.OPEN, NOW, 7L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-202")
    void whenAnOpenTicketIsAssigned_thenItIsAssignedToTheTechnician() {
        MaintenanceTicket ticket =
                MaintenanceTicket.lowBattery("AV-01", NOW, 7L).withId(5L);

        MaintenanceTicket assigned = ticket.assignTo(42L);

        assertThat(assigned.id()).isEqualTo(5L);
        assertThat(assigned.status()).isEqualTo(TicketStatus.ASSIGNED);
        assertThat(assigned.technicianId()).isEqualTo(42L);
    }

    @Test
    @Requirement("HE-202")
    void whenAnAssignedTicketIsAssignedToAnotherTechnician_thenTheNewTechnicianHasIt() {
        MaintenanceTicket ticket =
                new MaintenanceTicket(5L, "AV-01", TicketReason.LOW_BATTERY, null, TicketStatus.ASSIGNED, NOW, 7L, 42L);

        assertThat(ticket.assignTo(43L).technicianId()).isEqualTo(43L);
    }

    @Test
    @Requirement("HE-202")
    void whenAResolvedTicketIsAssigned_thenItIsRefused() {
        MaintenanceTicket ticket = new MaintenanceTicket(
                5L, "AV-01", TicketReason.LOW_BATTERY, null, TicketStatus.RESOLVED, NOW, 7L, null);

        assertThatThrownBy(() -> ticket.assignTo(42L)).isInstanceOf(TicketAlreadyResolvedException.class);
    }

    @Test
    @Requirement("HE-202")
    void whenAnOpenTicketHasATechnician_thenItIsRefused() {
        assertThatThrownBy(() -> new MaintenanceTicket(
                        5L, "AV-01", TicketReason.LOW_BATTERY, null, TicketStatus.OPEN, NOW, 7L, 42L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-202")
    void whenAnAssignedTicketHasNoTechnician_thenItIsRefused() {
        assertThatThrownBy(() -> new MaintenanceTicket(
                        5L, "AV-01", TicketReason.LOW_BATTERY, null, TicketStatus.ASSIGNED, NOW, 7L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
