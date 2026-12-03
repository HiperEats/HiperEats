package pt.ua.hipereats.application.port.out;

import java.util.List;
import java.util.Optional;
import pt.ua.hipereats.domain.account.UserAccount;

/** Outbound port: where the accounts are kept. */
public interface UserAccountRepository {

    /** @param email already normalized ({@link UserAccount#normalizeEmail}) */
    Optional<UserAccount> findByEmail(String email);

    Optional<UserAccount> findById(long id);

    /**
     * Saves a new account, or the changes of an existing one (same id), and returns it with its id.
     *
     * @throws pt.ua.hipereats.application.EmailAlreadyUsedException when another account has the email
     */
    UserAccount save(UserAccount account);

    /**
     * The active admins, ordered by id, locked until the transaction ends. Two admins who change
     * accounts at the same moment then run one after the other, and the second sees the first.
     */
    List<UserAccount> lockActiveAdmins();

    /** Every account, ordered by email. */
    List<UserAccount> findAll();

    /** Whether any account, active or not, is an admin (HE-35: the first admin). */
    boolean anyAdmin();
}
