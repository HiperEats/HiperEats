package pt.ua.hipereats.adapters.in.scheduling;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.in.ExpireReservationsUseCase;

/**
 * Every minute, releases the reservations not used within their validity (HE-33, BR5). A reservation
 * can be used for up to a minute after it expires: the start of a use checks the validity itself.
 *
 * <p>Off when {@code hipereats.reservations.expiry-job.enabled} is false: the application started for the
 * tests ({@link pt.ua.hipereats.IntegrationTest}) runs without it, so that it does not expire the
 * reservations of a scenario on the shared test clock. The scenarios expire them through the use case.
 */
@Component
@ConditionalOnProperty(name = "hipereats.reservations.expiry-job.enabled", matchIfMissing = true)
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
