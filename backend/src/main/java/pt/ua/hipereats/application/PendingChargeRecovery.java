package pt.ua.hipereats.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.ua.hipereats.application.port.in.RecoverPendingChargesUseCase;
import pt.ua.hipereats.application.port.out.ChargeRepository;
import pt.ua.hipereats.domain.charge.Charge;

/**
 * Fails the charges left PENDING by a stop between the end of a use and its payment (HE-204, BR7). Run at
 * start-up, so that the chain's staff can follow them up: a charge that was never answered is not paid.
 */
@Service
public class PendingChargeRecovery implements RecoverPendingChargesUseCase {

    private static final Logger log = LoggerFactory.getLogger(PendingChargeRecovery.class);

    private final ChargeRepository charges;

    public PendingChargeRecovery(ChargeRepository charges) {
        this.charges = charges;
    }

    @Override
    @Transactional
    public int failPendingCharges() {
        int failed = 0;
        for (Charge pending : charges.findAllPending()) {
            charges.save(pending.failed());
            log.warn("Charge {} of {} was still pending at start-up: marked FAILED", pending.id(), subjectOf(pending));
            failed++;
        }
        return failed;
    }

    /** What the charge is for: the use of an overtime charge (HE-204), the ticket of a damage charge (HE-205). */
    private static String subjectOf(Charge charge) {
        return charge.bookingId() != null ? "use " + charge.bookingId() : "ticket " + charge.maintenanceTicketId();
    }
}
