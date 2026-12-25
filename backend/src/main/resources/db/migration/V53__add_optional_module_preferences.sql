-- Preferências de módulos opcionais da navegação web (issue #183).
-- Sem linha, valem os padrões: carteira, business e agents desligados.
CREATE TABLE optional_module_preference (
    user_id UUID PRIMARY KEY REFERENCES user_account(id) ON DELETE CASCADE,
    carteira BOOLEAN NOT NULL DEFAULT FALSE,
    business BOOLEAN NOT NULL DEFAULT FALSE,
    agents BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL
);
