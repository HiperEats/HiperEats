package pt.ua.hipereats.adapters.in.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.in.ResendUnlockCommandsUseCase;

/**
 * Every second, resends the unlock commands that got no acknowledgement in time, or gives them up after
 * their last attempt (HE-196, BR12). Checking every second keeps a resend within a second of its 10 s.
 *
 * <p>Off when {@code hipereats.unlock.resend-job.enabled} is false: the application started for the tests
 * ({@link pt.ua.hipereats.IntegrationTest}) runs without it, so that it does not resend on the shared test
 * clock. The scenarios resend through the use case.
 */
@Component
@ConditionalOnProperty(name = "hipereats.unlock.resend-job.enabled", matchIfMissing = true)
class UnlockResendJob {

    private final ResendUnlockCommandsUseCase resend;

    UnlockResendJob(ResendUnlockCommandsUseCase resend) {
        this.resend = resend;
    }

    @Scheduled(fixedDelayString = "${hipereats.unlock.resend-job.interval:PT1S}")
    void run() {
        // HE-196: not implemented yet
    }
}
