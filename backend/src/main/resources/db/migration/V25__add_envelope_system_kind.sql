-- Verba de sistema por usuário (issue #114): "Sem categoria". Nula nas verbas comuns.
ALTER TABLE envelope ADD COLUMN system_kind VARCHAR(20);

CREATE UNIQUE INDEX envelope_owner_system_kind_uidx
    ON envelope (owner_id, system_kind) WHERE system_kind IS NOT NULL;
