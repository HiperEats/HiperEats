package pt.ua.hipereats.application;

/** The new rules of use are incomplete or outside the allowed limits (HE-483): refused with {@code 400}. */
public class InvalidRulesOfUseException extends RuntimeException {

    public InvalidRulesOfUseException(String message) {
        super(message);
    }
}
