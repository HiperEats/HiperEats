package pt.ua.hipereats.domain.maintenance;

/**
 * What the technician recorded about the scooter when closing its ticket (BR11, HE-203; charged in HE-205): no damage, damage by
 * negligence, or a missing scooter. Both damages are charged to the chain at the scooter's contract value.
 */
public enum TicketDamage {
    NONE,
    NEGLIGENCE,
    MISSING
}
