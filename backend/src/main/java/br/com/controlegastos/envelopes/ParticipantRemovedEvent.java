package br.com.controlegastos.envelopes;

import java.util.UUID;

/** Publicado de forma síncrona, na transação da remoção do participante (ADR-0041). */
public record ParticipantRemovedEvent(UUID envelopeId, UUID userId, UUID removedBy) {
}
