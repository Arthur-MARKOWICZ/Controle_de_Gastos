package br.com.controlegastos.sharing.application;

import java.util.List;
import java.util.UUID;

/** Modo proporcional exige consentimento e renda de todos os membros; carrega só quem falta, nunca valores. */
public class IncomeConsentMissingException extends RuntimeException {

    private final List<UUID> missingUserIds;

    public IncomeConsentMissingException(List<UUID> missingUserIds) {
        super("Falta consentimento de renda de participantes da divisão");
        this.missingUserIds = List.copyOf(missingUserIds);
    }

    public List<UUID> missingUserIds() {
        return missingUserIds;
    }
}
