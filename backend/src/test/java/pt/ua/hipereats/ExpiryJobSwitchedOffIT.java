package pt.ua.hipereats;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

/**
 * The application started for the tests runs without the reservation expiry job (HE-33). The job runs
 * every minute on the clock of the tests, so it could expire a reservation that a scenario is checking;
 * the scenarios expire the reservations themselves, through the use case.
 */
@IntegrationTest
@Requirement("HE-33")
class ExpiryJobSwitchedOffIT {

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("BR5: the expiry job is not a bean of the application started for the tests")
    void whenTheApplicationStartsForTheTests_thenTheExpiryJobIsNotRunning() {
        // The name is the default one of the @Component class ReservationExpiryJob, which is package-private.
        assertThat(context.containsBean("reservationExpiryJob")).isFalse();
    }
}
