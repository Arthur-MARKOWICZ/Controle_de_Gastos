package br.com.controlegastos.identity.infrastructure;

import br.com.controlegastos.identity.domain.OptionalModulePreference;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface OptionalModulePreferenceRepository extends JpaRepository<OptionalModulePreference, UUID> {

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            INSERT INTO optional_module_preference (user_id, carteira, business, agents, updated_at)
            VALUES (:userId, :carteira, :business, :agents, :updatedAt)
            ON CONFLICT (user_id) DO UPDATE SET
                carteira = EXCLUDED.carteira,
                business = EXCLUDED.business,
                agents = EXCLUDED.agents,
                updated_at = EXCLUDED.updated_at
            """, nativeQuery = true)
    void upsert(
            @Param("userId") UUID userId,
            @Param("carteira") boolean carteira,
            @Param("business") boolean business,
            @Param("agents") boolean agents,
            @Param("updatedAt") Instant updatedAt
    );
}
