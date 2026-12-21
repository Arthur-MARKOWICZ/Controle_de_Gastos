package br.com.controlegastos.envelopes.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.controlegastos.shared.money.Money;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class EnvelopeTest {

    private static final Instant NOW = Instant.parse("2026-09-01T12:00:00Z");

    @Test
    void createsSavingsTargetWithAZeroMonthlyAllocationAndTotalTarget() {
        Envelope envelope = Envelope.create(
                UUID.randomUUID(), "Notebook", EnvelopePurpose.SAVINGS_TARGET,
                Money.zero(), Money.brl("1000.00"), NOW);

        assertThat(envelope.baseAmount()).isEqualTo(Money.zero());
        assertThat(envelope.targetAmount()).isEqualTo(Money.brl("1000.00"));
        assertThat(envelope.targetReachedAt()).isNull();
    }

    @Test
    void rejectsSavingsTargetWithMonthlyAllocationOrMissingTarget() {
        assertThatThrownBy(() -> Envelope.create(
                UUID.randomUUID(), "Notebook", EnvelopePurpose.SAVINGS_TARGET,
                Money.brl("10.00"), Money.brl("1000.00"), NOW))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> Envelope.create(
                UUID.randomUUID(), "Notebook", EnvelopePurpose.SAVINGS_TARGET,
                Money.zero(), null, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void recordsTheFirstTargetAchievementOnlyOnce() {
        Envelope envelope = Envelope.create(
                UUID.randomUUID(), "Notebook", EnvelopePurpose.SAVINGS_TARGET,
                Money.zero(), Money.brl("1000.00"), NOW);
        Instant firstCrossing = Instant.parse("2026-09-10T12:00:00Z");

        assertThat(envelope.recordTargetReached(firstCrossing)).isTrue();
        assertThat(envelope.recordTargetReached(Instant.parse("2026-09-11T12:00:00Z"))).isFalse();
        assertThat(envelope.targetReachedAt()).isEqualTo(firstCrossing);
    }

    @Test
    void changingTheTargetDoesNotClearTheFirstAchievement() {
        Envelope envelope = Envelope.create(
                UUID.randomUUID(), "Notebook", EnvelopePurpose.SAVINGS_TARGET,
                Money.zero(), Money.brl("1000.00"), NOW);
        Instant firstCrossing = Instant.parse("2026-09-10T12:00:00Z");
        envelope.recordTargetReached(firstCrossing);

        envelope.changeTargetAmount(Money.brl("2000.00"));

        assertThat(envelope.targetAmount()).isEqualTo(Money.brl("2000.00"));
        assertThat(envelope.targetReachedAt()).isEqualTo(firstCrossing);
    }

    @Test
    void createsEnvelopeWithoutWealthAllocationByDefault() {
        Envelope envelope = Envelope.create(
                UUID.randomUUID(), "Mercado", EnvelopePurpose.LIMIT, Money.brl("400.00"), NOW);

        assertThat(envelope.wealthAllocation()).isFalse();
    }

    @Test
    void marksAndUnmarksWealthAllocationOnTheWholeEnvelope() {
        Envelope envelope = Envelope.create(
                UUID.randomUUID(), "Investimentos", EnvelopePurpose.LIMIT, Money.brl("500.00"), NOW);

        envelope.markWealthAllocation(true);
        assertThat(envelope.wealthAllocation()).isTrue();

        envelope.markWealthAllocation(false);
        assertThat(envelope.wealthAllocation()).isFalse();
    }

    @Test
    void uncategorizedEnvelopeIsASystemLimitWithZeroBase() {
        UUID owner = UUID.randomUUID();
        Envelope envelope = Envelope.createUncategorized(owner, NOW);

        assertThat(envelope.isSystem()).isTrue();
        assertThat(envelope.name()).isEqualTo("Sem categoria");
        assertThat(envelope.purpose()).isEqualTo(EnvelopePurpose.LIMIT);
        assertThat(envelope.baseAmount()).isEqualTo(Money.zero());
        assertThat(envelope.ownerId()).isEqualTo(owner);
    }

    @Test
    void systemEnvelopeRefusesRenameFinancialChangeWealthMarkAndArchive() {
        Envelope envelope = Envelope.createUncategorized(UUID.randomUUID(), NOW);

        assertThatThrownBy(() -> envelope.rename("Outro")).isInstanceOf(SystemEnvelopeException.class);
        assertThatThrownBy(() -> envelope.changeBaseAmount(Money.brl("10.00"))).isInstanceOf(SystemEnvelopeException.class);
        assertThatThrownBy(() -> envelope.changePurpose(EnvelopePurpose.FIXED)).isInstanceOf(SystemEnvelopeException.class);
        assertThatThrownBy(() -> envelope.changeFinancialConfiguration(EnvelopePurpose.LIMIT, Money.zero(), null))
                .isInstanceOf(SystemEnvelopeException.class);
        assertThatThrownBy(() -> envelope.markWealthAllocation(true)).isInstanceOf(SystemEnvelopeException.class);
        assertThatThrownBy(() -> envelope.archive(NOW)).isInstanceOf(SystemEnvelopeException.class);
        assertThat(envelope.isArchived()).isFalse();
        assertThat(envelope.name()).isEqualTo("Sem categoria");
    }

    @Test
    void regularEnvelopeIsNotSystem() {
        assertThat(Envelope.create(UUID.randomUUID(), "Sem categoria", EnvelopePurpose.LIMIT, Money.zero(), NOW).isSystem())
                .isFalse();
    }

    @Test
    void resetsAGoalOnlyWithPendingPositiveAmountOncePerMonth() {
        Envelope goal = Envelope.create(UUID.randomUUID(), "Meta", EnvelopePurpose.GOAL, Money.brl("100.00"), NOW);
        java.time.YearMonth month = java.time.YearMonth.of(2026, 10);

        assertThatThrownBy(() -> goal.resetGoal(month, Money.zero(), Money.brl("50.00")))
                .isInstanceOf(GoalResetNotAllowedException.class);
        assertThatThrownBy(() -> goal.resetGoal(month, Money.brl("10.00"), Money.brl("-5.00")))
                .isInstanceOf(GoalResetNotAllowedException.class);
        assertThat(goal.goalResetMonth()).isNull();

        goal.resetGoal(month, Money.brl("100.00"), Money.brl("100.00"));
        assertThat(goal.goalResetMonth()).isEqualTo(month);
        assertThatThrownBy(() -> goal.resetGoal(month, Money.brl("100.00"), Money.brl("100.00")))
                .isInstanceOf(GoalResetNotAllowedException.class);
    }

    @Test
    void rejectsResetOfNonGoalOrArchivedEnvelopes() {
        Envelope limit = Envelope.create(UUID.randomUUID(), "Limite", EnvelopePurpose.LIMIT, Money.brl("100.00"), NOW);
        java.time.YearMonth month = java.time.YearMonth.of(2026, 10);
        assertThatThrownBy(() -> limit.resetGoal(month, Money.brl("1.00"), Money.brl("1.00")))
                .isInstanceOf(IllegalArgumentException.class);

        Envelope goal = Envelope.create(UUID.randomUUID(), "Meta", EnvelopePurpose.GOAL, Money.brl("100.00"), NOW);
        goal.archive(NOW);
        assertThatThrownBy(() -> goal.resetGoal(month, Money.brl("1.00"), Money.brl("1.00")))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void systemEnvelopeRefusesReset() {
        Envelope system = Envelope.createUncategorized(UUID.randomUUID(), NOW);
        assertThatThrownBy(() -> system.resetGoal(java.time.YearMonth.of(2026, 10), Money.brl("1.00"), Money.brl("1.00")))
                .isInstanceOf(SystemEnvelopeException.class);
        assertThat(system.goalResetMonth()).isNull();
    }

    @Test
    void clearsTheResetMarkWhenTheGoalChangesPurpose() {
        Envelope goal = Envelope.create(UUID.randomUUID(), "Meta", EnvelopePurpose.GOAL, Money.brl("100.00"), NOW);
        goal.resetGoal(java.time.YearMonth.of(2026, 10), Money.brl("100.00"), Money.brl("100.00"));

        goal.changeFinancialConfiguration(EnvelopePurpose.LIMIT, Money.brl("100.00"), null);

        assertThat(goal.goalResetMonth()).isNull();
    }
}
