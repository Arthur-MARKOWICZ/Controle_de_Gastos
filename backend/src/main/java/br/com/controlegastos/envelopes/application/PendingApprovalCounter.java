package br.com.controlegastos.envelopes.application;

import java.util.UUID;
import org.springframework.modulith.NamedInterface;

/** Porta para o card da verba mostrar gastos aguardando aprovação; implementada pelo módulo sharing (ADR-0041). */
@NamedInterface
public interface PendingApprovalCounter {

    int pendingCount(UUID envelopeId);
}
