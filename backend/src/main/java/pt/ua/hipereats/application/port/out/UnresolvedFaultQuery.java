package pt.ua.hipereats.application.port.out;

/** Outbound port: whether a fault of a scooter already has a maintenance ticket to resolve (HE-197). */
@FunctionalInterface
public interface UnresolvedFaultQuery {

    /** Whether the scooter has a ticket for this fault that is not resolved yet. */
    boolean hasUnresolvedTicket(String scooterCode, String faultCode);
}
