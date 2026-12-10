package pt.ua.hipereats.adapters.in.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import pt.ua.hipereats.application.port.in.ExpireReservationsUseCase;

/** The expiry job can be switched off by a property (HE-33), as the tests of the whole application do. */
class ReservationExpiryJobConditionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(ExpireReservationsUseCase.class, () -> Mockito.mock(ExpireReservationsUseCase.class))
            .withUserConfiguration(ReservationExpiryJob.class);

    @Requirement("HE-33")
    @Test
    @DisplayName("BR5: the expiry job runs when the property is not set")
    void whenThePropertyIsNotSet_thenTheJobRuns() {
        runner.run(context -> assertThat(context).hasSingleBean(ReservationExpiryJob.class));
    }

    @Requirement("HE-33")
    @Test
    @DisplayName("The expiry job does not run when hipereats.reservations.expiry-job.enabled is false")
    void whenThePropertyIsFalse_thenTheJobDoesNotRun() {
        runner.withPropertyValues("hipereats.reservations.expiry-job.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(ReservationExpiryJob.class));
    }
}
