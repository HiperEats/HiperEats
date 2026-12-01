package pt.ua.hipereats.application;

/**
 * The identity provider refused the password of a new account because it does not meet the
 * password policy (HE-35): at least 8 characters, and not the email (assumption, not in the
 * Product Specification).
 */
public class PasswordRejectedException extends RuntimeException {

    public PasswordRejectedException(String reason) {
        super("The password does not meet the password policy: " + reason);
    }
}
