package pt.ua.hipereats.domain.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The ticket opened when a use ends after the courier reported a problem with its scooter (HE-201). */
class CourierReportTicketTest {

    private static final Instant NOW = Instant.parse("2026-12-14T19:40:00Z");
    private static final Instant DUE = Instant.parse("2026-12-14T21:40:00Z");

    @Test
    @Requirement("HE-201")
    @DisplayName("BR8: the ticket of a problem reported by the courier keeps what the courier wrote and the use")
    void whenACourierReportedAProblem_thenAnOpenTicketKeepsWhatTheCourierWrote() {
        MaintenanceTicket ticket = MaintenanceTicket.reportedByCourier("AV-01", "The brakes are loose", NOW, DUE, 7L);

        assertThat(ticket)
                .extracting(
                        MaintenanceTicket::scooterCode,
                        MaintenanceTicket::reason,
                        MaintenanceTicket::description,
                        MaintenanceTicket::faultCode,
                        MaintenanceTicket::status,
                        MaintenanceTicket::openedAt,
                        MaintenanceTicket::dueAt,
                        MaintenanceTicket::bookingId)
                .containsExactly(
                        "AV-01",
                        TicketReason.COURIER_REPORT,
                        "The brakes are loose",
                        null,
                        TicketStatus.OPEN,
                        NOW,
                        DUE,
                        7L);
    }

    @Test
    @Requirement("HE-201")
    void whenACourierReportHasNoDescription_thenItIsRefused() {
        assertThatThrownBy(() -> new MaintenanceTicket(
                        null, "AV-01", TicketReason.COURIER_REPORT, null, null, TicketStatus.OPEN, NOW, DUE, 7L, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @Requirement("HE-201")
    void whenACourierReportIsAssigned_thenItKeepsItsDescription() {
        MaintenanceTicket assigned = MaintenanceTicket.reportedByCourier("AV-01", "The brakes are loose", NOW, DUE, 7L)
                .withId(1L)
                .assignTo(4L);

        assertThat(assigned.description()).isEqualTo("The brakes are loose");
        assertThat(assigned.status()).isEqualTo(TicketStatus.ASSIGNED);
    }
}
