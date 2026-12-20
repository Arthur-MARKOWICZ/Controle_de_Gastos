package br.com.controlegastos.identity.infrastructure;

import br.com.controlegastos.identity.domain.AgentPairing;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AgentPairingRepository extends JpaRepository<AgentPairing, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select pairing from AgentPairing pairing where pairing.userCodeHash = :hash")
    Optional<AgentPairing> findLockedByUserCodeHash(@Param("hash") String hash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select pairing from AgentPairing pairing where pairing.deviceSecretHash = :hash")
    Optional<AgentPairing> findLockedByDeviceSecretHash(@Param("hash") String hash);

    @Modifying
    @Query("delete from AgentPairing pairing where pairing.expiresAt < :cutoff")
    int deleteEndedBefore(@Param("cutoff") Instant cutoff);
}
