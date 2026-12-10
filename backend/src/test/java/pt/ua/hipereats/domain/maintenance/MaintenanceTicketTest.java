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
        assertThatThrownBy(() ->
                        new MaintenanceTicket(null, "AV-01", TicketReason.FAULT, null, TicketStatus.OPEN, NOW, 7L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
