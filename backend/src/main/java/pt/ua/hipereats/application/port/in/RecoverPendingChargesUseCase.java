package pt.ua.hipereats.application.port.in;

/** Inbound port: the charges left PENDING by a stop are failed at start-up (HE-204, BR7). */
public interface RecoverPendingChargesUseCase {

    /**
     * Fails every charge still PENDING. At start-up nothing is paying any more, so their payment is not known.
     *
     * @return how many charges were failed
     */
    int failPendingCharges();
}
