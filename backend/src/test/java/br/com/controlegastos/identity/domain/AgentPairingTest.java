package br.com.controlegastos.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AgentPairingTest {

    private static final Instant START = Instant.parse("2026-12-20T12:00:00Z");
    private static final Duration LIFETIME = Duration.ofMinutes(10);
    private static final Duration INTERVAL = Duration.ofSeconds(5);

    private AgentPairing pairing() {
        return AgentPairing.start("codigo", "segredo", "Cursor em notebook", START, LIFETIME);
    }

    @Test
    void expiresAfterTenMinutes() {
        AgentPairing pairing = pairing();

        assertThat(pairing.isPendingAt(START.plus(Duration.ofMinutes(9)))).isTrue();
        assertThat(pairing.isPendingAt(START.plus(LIFETIME))).isFalse();
        assertThat(pairing.isExpiredAt(START.plus(LIFETIME))).isTrue();
    }

    @Test
    void approvalBindsTheUserAndEndsThePendingState() {
        AgentPairing pairing = pairing();
        UUID userId = UUID.randomUUID();

        pairing.approve(userId, START.plusSeconds(30));

        assertThat(pairing.isApproved()).isTrue();
        assertThat(pairing.approvedBy()).isEqualTo(userId);
        assertThat(pairing.isPendingAt(START.plusSeconds(31))).isFalse();
        assertThatThrownBy(() -> pairing.approve(UUID.randomUUID(), START.plusSeconds(31)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void deniedPairingCannotBeApproved() {
        AgentPairing pairing = pairing();
        pairing.deny(START.plusSeconds(10));

        assertThat(pairing.isDenied()).isTrue();
        assertThatThrownBy(() -> pairing.approve(UUID.randomUUID(), START.plusSeconds(11)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void canOnlyBeConsumedOnceAfterApproval() {
        AgentPairing pairing = pairing();
        assertThatThrownBy(() -> pairing.consume(START)).isInstanceOf(IllegalStateException.class);

        pairing.approve(UUID.randomUUID(), START.plusSeconds(1));
        pairing.consume(START.plusSeconds(6));

        assertThatThrownBy(() -> pairing.consume(START.plusSeconds(7))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void pollingFasterThanTheIntervalIsRejected() {
        AgentPairing pairing = pairing();

        assertThat(pairing.registerPoll(START, INTERVAL)).isTrue();
        assertThat(pairing.registerPoll(START.plusSeconds(2), INTERVAL)).isFalse();
        assertThat(pairing.registerPoll(START.plusSeconds(5), INTERVAL)).isTrue();
    }
}
