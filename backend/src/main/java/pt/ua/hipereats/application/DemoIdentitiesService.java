package pt.ua.hipereats.application;

import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.port.in.DemoIdentitiesUseCase;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * The identities of the demo accounts (HE-477). The demo data ({@code db/demo}) can only write to the
 * platform's database, so it creates the accounts there; their identities, with a password, can only
 * be created in the identity provider, which this does at start-up.
 *
 * <p>An admin never gets the shared demo password, even with an email in the demo domain: anyone who
 * knows DEMO_PASSWORD could otherwise log in as that admin after the identities are erased.
 */
@Service
public class DemoIdentitiesService implements DemoIdentitiesUseCase {

    private static final Logger LOG = LoggerFactory.getLogger(DemoIdentitiesService.class);

    private final UserAccountRepository accounts;
    private final IdentityProvider identityProvider;

    public DemoIdentitiesService(UserAccountRepository accounts, IdentityProvider identityProvider) {
        this.accounts = accounts;
        this.identityProvider = identityProvider;
    }

    /**
     * {@inheritDoc}
     *
     * <p>An account the identity provider refuses is logged with its email and skipped, so the
     * others still get their identity. When the identity provider is unavailable, or refuses the
     * password (which every account shares), it stops: the exception says why, and the log how many
     * identities were created before.
     */
    @Override
    public int registerDemoIdentities(String emailDomain, String password) {
        String suffix = "@" + emailDomain.toLowerCase(Locale.ROOT);
        int created = 0;
        for (UserAccount account : accounts.findAll()) {
            if (account.role() == Role.ADMIN || !account.email().endsWith(suffix)) {
                continue;
            }
            try {
                identityProvider.register(account.email(), password);
                created++;
            } catch (EmailAlreadyUsedException e) {
                // Created at an earlier start: it keeps its password, which someone may have changed.
            } catch (IdentityProviderUnavailableException | PasswordRejectedException e) {
                LOG.warn("Stopped after creating the identities of {} demo accounts", created);
                throw e;
            } catch (RuntimeException e) {
                LOG.warn("The demo account {} got no identity: {}", account.email(), e.getMessage());
            }
        }
        return created;
    }
}
