package pt.ua.hipereats.application;

import java.util.Locale;
import org.springframework.stereotype.Service;
import pt.ua.hipereats.application.port.in.DemoIdentitiesUseCase;
import pt.ua.hipereats.application.port.out.IdentityProvider;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.UserAccount;

/**
 * The identities of the demo accounts (HE-477). The demo data ({@code db/demo}) can only write to the
 * platform's database, so it creates the accounts there; their identities, with a password, can only
 * be created in the identity provider, which this does at start-up.
 */
@Service
public class DemoIdentitiesService implements DemoIdentitiesUseCase {

    private final UserAccountRepository accounts;
    private final IdentityProvider identityProvider;

    public DemoIdentitiesService(UserAccountRepository accounts, IdentityProvider identityProvider) {
        this.accounts = accounts;
        this.identityProvider = identityProvider;
    }

    @Override
    public int registerDemoIdentities(String emailDomain, String password) {
        String suffix = "@" + emailDomain.toLowerCase(Locale.ROOT);
        int created = 0;
        for (UserAccount account : accounts.findAll()) {
            if (!account.email().endsWith(suffix)) {
                continue;
            }
            try {
                identityProvider.register(account.email(), password);
                created++;
            } catch (EmailAlreadyUsedException e) {
                // Created at an earlier start: it keeps its password, which someone may have changed.
            }
        }
        return created;
    }
}
