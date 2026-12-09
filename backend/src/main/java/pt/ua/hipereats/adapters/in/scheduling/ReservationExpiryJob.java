package pt.ua.hipereats.adapters.in.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.in.ExpireReservationsUseCase;

/**
 * Every minute, releases the reservations not used within their validity (HE-33, BR5). A reservation
 * can be used for up to a minute after it expires: the start of a use checks the validity itself.
 */
@Component
class ReservationExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryJob.class);

    private final ExpireReservationsUseCase expire;

    ReservationExpiryJob(ExpireReservationsUseCase expire) {
        this.expire = expire;
    }

    @Scheduled(fixedDelayString = "PT1M")
    void run() {
        int expired = expire.expireReservations();
        if (expired > 0) {
            log.info("{} reservation(s) expired", expired);
        }
    }
}
