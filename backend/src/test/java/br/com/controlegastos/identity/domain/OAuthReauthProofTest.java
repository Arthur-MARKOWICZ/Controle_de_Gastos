package br.com.controlegastos.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OAuthReauthProofTest {

    private static final Instant START = Instant.parse("2026-12-24T12:00:00Z");
    private static final Duration LIFETIME = Duration.ofMinutes(5);

    @Test
    @DisplayName("prova válida pode ser consumida uma vez antes de expirar")
    void consomeUmaVez() {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        OAuthReauthProof proof = OAuthReauthProof.issue(userId, sessionId, "hash", START, LIFETIME);

        assertThat(proof.canBeConsumedAt(START)).isTrue();
        assertThat(proof.belongsTo(userId, sessionId)).isTrue();
        proof.consume(START.plusSeconds(1));
        assertThat(proof.canBeConsumedAt(START.plusSeconds(2))).isFalse();
    }

    @Test
    @DisplayName("prova expirada não pode ser consumida")
    void expirada() {
        OAuthReauthProof proof = OAuthReauthProof.issue(UUID.randomUUID(), UUID.randomUUID(), "hash", START, LIFETIME);

        assertThat(proof.canBeConsumedAt(START.plus(LIFETIME))).isFalse();
        assertThatThrownBy(() -> proof.consume(START.plus(LIFETIME))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("prova já consumida recusa replay")
    void replay() {
        OAuthReauthProof proof = OAuthReauthProof.issue(UUID.randomUUID(), UUID.randomUUID(), "hash", START, LIFETIME);
        proof.consume(START);

        assertThatThrownBy(() -> proof.consume(START.plusSeconds(1))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("prova não pertence a outro titular")
    void outroUsuario() {
        OAuthReauthProof proof = OAuthReauthProof.issue(UUID.randomUUID(), UUID.randomUUID(), "hash", START, LIFETIME);

        assertThat(proof.belongsTo(UUID.randomUUID(), proof.sessionId())).isFalse();
    }

    @Test
    @DisplayName("prova não pertence a outra sessão")
    void outraSessao() {
        OAuthReauthProof proof = OAuthReauthProof.issue(UUID.randomUUID(), UUID.randomUUID(), "hash", START, LIFETIME);

        assertThat(proof.belongsTo(proof.userId(), UUID.randomUUID())).isFalse();
    }

    @Test
    @DisplayName("consumo no instante de expiração falha")
    void noLimiteDeExpiracao() {
        OAuthReauthProof proof = OAuthReauthProof.issue(UUID.randomUUID(), UUID.randomUUID(), "hash", START, LIFETIME);

        assertThatThrownBy(() -> proof.consume(START.plus(LIFETIME))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("prova ainda válida um segundo antes de expirar")
    void aindaValidaAntesDeExpirar() {
        OAuthReauthProof proof = OAuthReauthProof.issue(UUID.randomUUID(), UUID.randomUUID(), "hash", START, LIFETIME);

        assertThat(proof.canBeConsumedAt(START.plus(LIFETIME).minusSeconds(1))).isTrue();
    }
}
