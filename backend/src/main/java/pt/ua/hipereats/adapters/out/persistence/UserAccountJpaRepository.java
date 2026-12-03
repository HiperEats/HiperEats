package pt.ua.hipereats.adapters.out.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import pt.ua.hipereats.domain.account.Role;

/** Spring Data repository of the entity; used only by {@link JpaUserAccountRepository}. */
interface UserAccountJpaRepository extends JpaRepository<UserAccountEntity, Long> {

    Optional<UserAccountEntity> findByEmail(String email);

    List<UserAccountEntity> findAllByOrderByEmail();

    boolean existsByRole(Role role);

    /** {@code SELECT ... FOR UPDATE}: the rows stay locked until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from UserAccountEntity a where a.role = :role and a.active = true order by a.id")
    List<UserAccountEntity> findActiveByRoleForUpdate(@Param("role") Role role);
}
