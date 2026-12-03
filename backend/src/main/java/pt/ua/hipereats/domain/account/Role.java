package pt.ua.hipereats.domain.account;

/** The roles of the platform (AGENTS.md, section 1). Each account has exactly one. */
public enum Role {
    COURIER,
    TECHNICIAN,
    OPERATOR,
    CHAIN_MANAGER,
    ADMIN;

    /** Couriers and technicians work at one store (HE-35); the other roles have no store. */
    public boolean belongsToStore() {
        return this == COURIER || this == TECHNICIAN;
    }
}
