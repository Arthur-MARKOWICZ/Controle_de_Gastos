package br.com.controlegastos.identity.infrastructure;

import br.com.controlegastos.identity.domain.OAuthReauthProof;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OAuthReauthProofRepository extends JpaRepository<OAuthReauthProof, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select proof from OAuthReauthProof proof where proof.tokenHash = :hash")
    Optional<OAuthReauthProof> findLockedByTokenHash(@Param("hash") String hash);

    @Modifying
    @Query("delete from OAuthReauthProof proof where proof.expiresAt < :cutoff "
            + "or (proof.consumedAt is not null and proof.consumedAt < :cutoff)")
    int deleteEndedBefore(@Param("cutoff") Instant cutoff);

    @Modifying
    @Query("delete from OAuthReauthProof proof where proof.userId = :userId")
    int deleteByUserId(@Param("userId") UUID userId);
}
