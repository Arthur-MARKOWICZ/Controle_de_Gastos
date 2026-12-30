package br.com.controlegastos.envelopes.infrastructure;

import br.com.controlegastos.envelopes.domain.BudgetSplit;
import br.com.controlegastos.envelopes.domain.BudgetSplitPart;
import br.com.controlegastos.envelopes.domain.BudgetSplitTemplate;
import br.com.controlegastos.envelopes.domain.EnvelopePurpose;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BudgetSplitRepository {

    private final JdbcTemplate jdbc;

    BudgetSplitRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Grava o cabeçalho e trava a linha do proprietário até o fim da transação, o que serializa confirmações
     * simultâneas. Chamar antes de calcular o disponível.
     */
    public void saveAndLock(UUID ownerId, BudgetSplitTemplate template, Instant now) {
        jdbc.update("""
                INSERT INTO budget_split(owner_id, template, updated_at) VALUES (?, ?, ?)
                ON CONFLICT (owner_id) DO UPDATE SET template = EXCLUDED.template, updated_at = EXCLUDED.updated_at
                """, ownerId, template.name(), Timestamp.from(now));
    }

    public void replaceParts(UUID ownerId, List<BudgetSplitPart> parts) {
        jdbc.update("DELETE FROM budget_split_part WHERE owner_id = ?", ownerId);
        for (int position = 0; position < parts.size(); position++) {
            BudgetSplitPart part = parts.get(position);
            jdbc.update("""
                    INSERT INTO budget_split_part(owner_id, position, name, purpose, wealth_allocation, percentage)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, ownerId, position, part.name(), part.purpose().name(), part.wealthAllocation(),
                    part.percentage());
        }
    }

    public Optional<BudgetSplit> findByOwnerId(UUID ownerId) {
        List<BudgetSplitTemplate> templates = jdbc.query("SELECT template FROM budget_split WHERE owner_id = ?",
                (rs, row) -> BudgetSplitTemplate.valueOf(rs.getString("template")), ownerId);
        if (templates.isEmpty()) {
            return Optional.empty();
        }
        List<BudgetSplitPart> parts = jdbc.query("""
                SELECT name, purpose, wealth_allocation, percentage FROM budget_split_part
                WHERE owner_id = ? ORDER BY position
                """,
                (rs, row) -> new BudgetSplitPart(rs.getString("name"),
                        EnvelopePurpose.valueOf(rs.getString("purpose")), rs.getBoolean("wealth_allocation"),
                        rs.getInt("percentage")),
                ownerId);
        return Optional.of(new BudgetSplit(templates.getFirst(), parts));
    }
}
