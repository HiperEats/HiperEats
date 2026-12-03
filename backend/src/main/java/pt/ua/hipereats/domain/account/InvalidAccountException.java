package pt.ua.hipereats.domain.account;

/**
 * The data of an account breaks a rule of the accounts (HE-35): an invalid email, no name, a store
 * where the role needs none or none where it needs one. The client sent invalid data (400).
 */
public class InvalidAccountException extends IllegalArgumentException {

    public InvalidAccountException(String message) {
        super(message);
    }
}
