package br.com.controlegastos.identity.infrastructure;

import br.com.controlegastos.identity.domain.UserNote;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserNoteRepository extends JpaRepository<UserNote, UUID> {
}
