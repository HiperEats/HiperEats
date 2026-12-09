package pt.ua.hipereats.application.port.in;

/**
 * Inbound port: the identities of the demo accounts (HE-477). The demo data creates the accounts on
 * the platform; this gives each one its identity, so that it can log in.
 */
public interface DemoIdentitiesUseCase {

    /**
     * Creates the identity of every account whose email is in this domain and has none yet, with this
     * password. An identity that already exists keeps its own password.
     *
     * @return how many identities were created
     */
    int registerDemoIdentities(String emailDomain, String password);
}
