package pt.ua.hipereats.application.port.in;

import pt.ua.hipereats.domain.account.UserAccount;

/** Inbound port: an admin creates an account (HE-35). */
public interface CreateAccountUseCase {

    /**
     * Creates the account on the platform and its identity, with the initial password, in the
     * identity provider: both or neither.
     *
     * @throws pt.ua.hipereats.domain.account.InvalidAccountException invalid data (400)
     * @throws pt.ua.hipereats.domain.fleet.StoreNotFoundException unknown store (404)
     * @throws pt.ua.hipereats.application.EmailAlreadyUsedException the email has an account or an
     *         identity already (409)
     * @throws pt.ua.hipereats.application.PasswordRejectedException the password does not meet the
     *         policy of the identity provider (400)
     * @throws pt.ua.hipereats.application.IdentityProviderUnavailableException the identity provider
     *         cannot be reached (503)
     */
    UserAccount createAccount(NewAccount account);
}
