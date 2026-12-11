package pt.ua.hipereats.adapters.in.scheduling;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;
import pt.ua.hipereats.application.port.in.RecoverPendingChargesUseCase;

/**
 * Runs the start-up recovery of the charges left PENDING (HE-204, BR7). It runs once the beans exist and before
 * the web server starts, so that no request of this run can create a charge that the recovery would fail.
 */
@Component
class PendingChargeRecoveryAtStartup implements SmartInitializingSingleton {

    private final RecoverPendingChargesUseCase recovery;

    PendingChargeRecoveryAtStartup(RecoverPendingChargesUseCase recovery) {
        this.recovery = recovery;
    }

    @Override
    public void afterSingletonsInstantiated() {
        recovery.failPendingCharges();
    }
}
