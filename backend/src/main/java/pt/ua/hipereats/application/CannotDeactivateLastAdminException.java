package pt.ua.hipereats.application;

/**
 * Deactivating this admin would leave no active admin, so nobody could manage the accounts any
 * more. Happens when two admins deactivate each other at the same moment (assumption, as for
 * {@link CannotDeactivateOwnAccountException}: the specification does not say it).
 */
public class CannotDeactivateLastAdminException extends RuntimeException {

    public CannotDeactivateLastAdminException() {
        super("This is the last active admin, so it cannot be deactivated");
    }
}
