package pt.ua.hipereats.application.port.in;

/**
 * Inbound port: the first admin of a new installation (HE-35), so that someone can log in and
 * create the other accounts.
 */
public interface FirstAdminUseCase {

    /**
     * Creates an admin with this email and initial password, only when the platform has no admin.
     *
     * @return whether the admin was created
     */
    boolean createFirstAdminIfNone(String email, String password);
}
