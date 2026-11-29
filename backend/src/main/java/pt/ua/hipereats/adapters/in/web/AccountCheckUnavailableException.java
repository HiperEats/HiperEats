package pt.ua.hipereats.adapters.in.web;

/**
 * The token is well signed, but whether its account is still active could not be checked, for
 * example because the database is down. Answered with 503: the token is not called invalid, so the
 * client does not throw it away and log the person out.
 */
class AccountCheckUnavailableException extends RuntimeException {

    AccountCheckUnavailableException(Throwable cause) {
        super("Could not check whether the account is still active", cause);
    }
}
