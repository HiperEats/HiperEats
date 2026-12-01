package pt.ua.hipereats.application;

/** Another account already has this email (HE-35): the email is the login name, so it is unique. */
public class EmailAlreadyUsedException extends RuntimeException {

    public EmailAlreadyUsedException(String email) {
        super("An account with the email " + email + " already exists");
    }
}
