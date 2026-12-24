package br.com.controlegastos.identity.infrastructure;

import br.com.controlegastos.identity.domain.UserAccount;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    Optional<UserAccount> findByEmailNormalized(String emailNormalized);

    @Query(value = "SELECT hashtext(:email) FROM "
            + "(SELECT pg_advisory_xact_lock(hashtext(:email))) AS acquired", nativeQuery = true)
    Integer lockNormalizedEmail(@Param("email") String emailNormalized);

    /**
     * Compare-and-swap do hash: atualiza só {@code password_hash} e {@code updated_at}
     * se o hash anterior ainda vale e a conta continua {@code ACTIVE}. Não altera a
     * entidade gerenciada, para o dirty-checking não reescrever as demais colunas.
     * {@code clearAutomatically = false} preserva sessão e demais entidades da
     * mesma transação de login.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = """
            UPDATE user_account
            SET password_hash = :newHash, updated_at = :updatedAt
            WHERE id = :id
              AND password_hash = :previousHash
              AND status = 'ACTIVE'
            """, nativeQuery = true)
    int upgradePasswordHashIfUnchanged(
            @Param("id") UUID id,
            @Param("previousHash") String previousHash,
            @Param("newHash") String newHash,
            @Param("updatedAt") Instant updatedAt);
}
