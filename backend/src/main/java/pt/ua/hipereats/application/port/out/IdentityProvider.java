package pt.ua.hipereats.application.port.out;

/**
 * Outbound port: the service that knows who each person is (HE-195). It keeps the passwords and
 * issues the access tokens; the platform never sees a stored password. Keycloak is the adapter, and
 * another identity provider can be plugged in without changing the use cases.
 *
 * <p>It only says who the person is. What they can do (role, store, active account) is decided by
 * the platform from its own accounts.
 */
public interface IdentityProvider {

    /**
     * Checks the email and password and returns an access token for them.
     *
     * @throws pt.ua.hipereats.application.InvalidCredentialsException when the email is unknown or
     *         the password is wrong (the caller cannot tell which, on purpose)
     * @throws pt.ua.hipereats.application.IdentityProviderUnavailableException when the identity
     *         provider cannot be reached
     */
    IssuedToken authenticate(String email, String password);

    /**
     * Creates the identity of a new account, with its initial password, so the person can log in.
     *
     * @throws pt.ua.hipereats.application.EmailAlreadyUsedException when an identity already has
     *         this email
     * @throws pt.ua.hipereats.application.PasswordRejectedException when the password does not meet
     *         the password policy
     * @throws pt.ua.hipereats.domain.account.InvalidAccountException when the identity provider
     *         refuses the data for another reason, for example an email it does not accept
     * @throws pt.ua.hipereats.application.IdentityProviderUnavailableException when the identity
     *         provider cannot be reached
     */
    void register(String email, String password);

    /**
     * Deletes the identity with this email, if there is one (HE-35). Used to undo a registration
     * whose answer was lost, so that no identity is left without its account on the platform.
     *
     * @throws pt.ua.hipereats.application.IdentityProviderUnavailableException when the identity
     *         provider cannot be reached
     */
    void remove(String email);
}
