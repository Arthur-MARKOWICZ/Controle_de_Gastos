-- ADR-0044: impressão digital da transação importada. A chave é o autor (não muda quando o gasto
-- é movido) e inclui excluídos logicamente, para que reimportar não recrie nada.
ALTER TABLE ledger_entry ADD COLUMN import_fingerprint VARCHAR(64);

CREATE UNIQUE INDEX ux_ledger_entry_import_fingerprint
    ON ledger_entry (author_id, import_fingerprint)
    WHERE import_fingerprint IS NOT NULL;
