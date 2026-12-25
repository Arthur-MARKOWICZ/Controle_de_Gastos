package br.com.controlegastos.identity.infrastructure;

import br.com.controlegastos.identity.domain.OptionalModulePreference;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OptionalModulePreferenceRepository extends JpaRepository<OptionalModulePreference, UUID> {
}
