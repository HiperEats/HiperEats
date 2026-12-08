package pt.ua.hipereats.adapters.out.persistence;

import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import pt.ua.hipereats.application.EmailAlreadyUsedException;
import pt.ua.hipereats.application.port.out.UserAccountRepository;
import pt.ua.hipereats.domain.account.Role;
import pt.ua.hipereats.domain.account.UserAccount;

/** Persistence adapter of the accounts, on PostgreSQL through JPA. */
@Repository
public class JpaUserAccountRepository implements UserAccountRepository {

    /** The unique constraint of the email (migration V202611261000). */
    private static final String EMAIL_UNIQUE = "user_accounts_email_unique";

    private final UserAccountJpaRepository jpa;

    public JpaUserAccountRepository(UserAccountJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<UserAccount> findByEmail(String email) {
        return jpa.findByEmail(email).map(UserAccountEntity::toDomain);
    }

    @Override
    public Optional<UserAccount> findById(long id) {
        return jpa.findById(id).map(UserAccountEntity::toDomain);
    }

    @Override
    public UserAccount save(UserAccount account) {
        // saveAndFlush: a repeated email fails here, not later at the end of the transaction. It can
        // still happen when two admins create the same email at the same moment (HE-35).
        try {
            return jpa.saveAndFlush(UserAccountEntity.from(account)).toDomain();
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && EMAIL_UNIQUE.equalsIgnoreCase(violation.getConstraintName())) {
                throw new EmailAlreadyUsedException(account.email());
            }
            throw e;
        }
    }

    @Override
    public List<UserAccount> lockActiveAdmins() {
        return jpa.findActiveByRoleForUpdate(Role.ADMIN).stream()
                .map(UserAccountEntity::toDomain)
                .toList();
    }

    @Override
    public List<UserAccount> findAll() {
        return jpa.findAllByOrderByEmail().stream()
                .map(UserAccountEntity::toDomain)
                .toList();
    }

    @Override
    public boolean anyAdmin() {
        return jpa.existsByRole(Role.ADMIN);
    }
}
