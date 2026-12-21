package br.com.controlegastos.identity.infrastructure;

import br.com.controlegastos.identity.application.SessionRepository;
import br.com.controlegastos.identity.domain.AuthSession;
import jakarta.persistence.LockModeType;
import br.com.controlegastos.identity.domain.SessionClientKind;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AuthSessionRepository extends JpaRepository<AuthSession, UUID>, SessionRepository {

    @Override
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select session from AuthSession session where session.id = :id")
    Optional<AuthSession> findLockedById(@Param("id") UUID id);

    @Override
    @Modifying
    @Query("update AuthSession session set session.revokedAt = :now, session.revocationReason = :reason "
            + "where session.userId = :userId and session.revokedAt is null")
    int revokeActiveByUserId(@Param("userId") UUID userId, @Param("now") Instant now, @Param("reason") String reason);

    @Override
    @Query("select session from AuthSession session where session.userId = :userId "
            + "and session.clientKind = :kind and session.revokedAt is null "
            + "and session.idleExpiresAt > :now and session.absoluteExpiresAt > :now "
            + "order by session.createdAt desc")
    List<AuthSession> findActiveByUserIdAndClientKind(
            @Param("userId") UUID userId, @Param("kind") SessionClientKind kind, @Param("now") Instant now);

    @Override
    @Modifying
    @Query("delete from AuthSession session where "
            + "(session.revokedAt is not null and session.revokedAt < :cutoff) or "
            + "(session.revokedAt is null and session.idleExpiresAt < :cutoff)")
    int deleteEndedBefore(@Param("cutoff") Instant cutoff);
}
