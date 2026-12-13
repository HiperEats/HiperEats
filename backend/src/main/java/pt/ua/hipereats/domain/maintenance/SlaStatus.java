package pt.ua.hipereats.domain.maintenance;

/** How a ticket that is not resolved stands against its SLA deadline (HE-62, BR16). */
public enum SlaStatus {
    ON_TIME,
    AT_RISK,
    BREACHED
}
