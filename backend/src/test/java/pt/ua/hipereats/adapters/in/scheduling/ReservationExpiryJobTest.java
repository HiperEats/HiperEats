package pt.ua.hipereats.adapters.in.scheduling;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import pt.ua.hipereats.application.port.in.ExpireReservationsUseCase;

/** The job that expires the reservations not used in time runs the use case (HE-33, BR5). */
class ReservationExpiryJobTest {

    @Requirement("HE-33")
    @Test
    void whenTheJobRuns_thenItExpiresTheReservations() {
        ExpireReservationsUseCase expire = Mockito.mock(ExpireReservationsUseCase.class);
        given(expire.expireReservations()).willReturn(2);

        new ReservationExpiryJob(expire).run();

        then(expire).should().expireReservations();
    }
}
