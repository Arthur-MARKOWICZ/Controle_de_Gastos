"use client";

import { useMemo, useState } from "react";
import { useLedgerSummary } from "../../hooks/useLedgerSummary";
import { useAuth } from "../../auth/auth-context";
import { ApiError, createApiClient, type EnvelopeDTO } from "../../lib/api";
import { currentMonthSaoPaulo } from "../../lib/dates";
import { formatBRLInputMask, maskToPlain } from "../../lib/money";
import { Dialog } from "../ui/Dialog";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { Notice } from "../ui/Notice";
import { useToast } from "../ui/ToastProvider";
import { Button } from "../ui/Button";
import { Field } from "../ui/Field";
import { PageHeader } from "../ui/PageHeader";
import { EnvelopeForm } from "../EnvelopeForm/EnvelopeForm";
import { ExpenseForm, type ExpenseResult } from "../ExpenseForm/ExpenseForm";
import { EnvelopeCard } from "../EnvelopeCard/EnvelopeCard";
import { AppShell } from "../AppShell/AppShell";
import { BalanceSimulation } from "../BalanceSimulation/BalanceSimulation";
import { contextChanger } from "../../lib/envelope-context";
import { useBusinessProfile } from "../../hooks/useBusinessProfile";
import { ParticipantsPanel } from "../ParticipantsPanel/ParticipantsPanel";
import { RecurringEntriesPanel } from "../RecurringEntriesPanel/RecurringEntriesPanel";
import styles from "../VerbasPage/Verbas.module.css";

const ARCHIVE_MESSAGE =
  "A verba deixa de aparecer nos próximos meses. Os lançamentos já registrados continuam no histórico.";

export function MetasPage({ email, onLogout }: { email: string; onLogout(): void }) {
  const { client } = useAuth();
  const { showToast } = useToast();
  const { summary, loading, busy, error, refresh } = useLedgerSummary();
  const api = useMemo(() => createApiClient(client), [client]);
  const [newGoal, setNewGoal] = useState(false);
  const [contribution, setContribution] = useState<EnvelopeDTO | null>(null);
  const [participantsTarget, setParticipantsTarget] = useState<EnvelopeDTO | null>(null);
  const [recurringTarget, setRecurringTarget] = useState<EnvelopeDTO | null>(null);
  const [editingTarget, setEditingTarget] = useState<EnvelopeDTO | null>(null);
  const [pendingArchive, setPendingArchive] = useState<EnvelopeDTO | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [failure, setFailure] = useState<string | null>(null);
  const contributionKind = contribution?.role === "OWNER" ? "CONTRIBUTION" : "EXPENSE";
  const envelopes = useMemo(() => summary?.envelopes ?? [], [summary]);
  const { profile } = useBusinessProfile();
  // A API não projeta verbas fora do orçamento pessoal, então a simulação não as oferece.
  const simulated = useMemo(() => envelopes.filter((e) => e.countsInPersonalBudget !== false), [envelopes]);
  const goals = useMemo(() => (summary?.envelopes ?? []).filter((envelope) => envelope.purpose === "GOAL"), [summary]);
  const targets = useMemo(() => (summary?.envelopes ?? []).filter((envelope) => envelope.purpose === "SAVINGS_TARGET"), [summary]);

  async function confirmArchive() {
    if (!pendingArchive) return;
    const envelope = pendingArchive;
    setPendingArchive(null);
    setFailure(null);
    try {
      await createApiClient(client).archiveEnvelope(envelope.id);
    } catch (e) {
      setFailure(e instanceof Error ? e.message : "Não foi possível encerrar a meta");
      return;
    }
    setFeedback(`Meta "${envelope.name}" encerrada.`);
    void refresh();
  }

  async function resetGoal(envelope: EnvelopeDTO) {
    await createApiClient(client).resetGoal(envelope.id);
    await refresh();
  }

  async function toggleWealthAllocation(envelope: EnvelopeDTO) {
    try {
      await createApiClient(client).updateEnvelope(envelope.id, {
        version: envelope.version,
        wealthAllocation: !envelope.wealthAllocation,
      });
      setFeedback(
        envelope.wealthAllocation
          ? `"${envelope.name}" voltou a contar como consumo`
          : `"${envelope.name}" marcada como alocação de patrimônio`,
      );
      void refresh();
    } catch {
      setFeedback("Não foi possível atualizar a classificação da meta");
    }
  }

  function contributionSaved(result: ExpenseResult) {
    setContribution(null);
    const message = result.targetJustReached
      ? "Parabéns! Você alcançou esta meta pela primeira vez."
      : contributionKind === "CONTRIBUTION"
        ? "Aporte registrado."
        : "Gasto registrado.";
    setFeedback(message);
    showToast({
      message,
      action: {
        label: "Desfazer",
        onClick: () => {
          void createApiClient(client)
            .deleteHistoryEntry(result.entryId)
            .then(() => {
              setFeedback("Lançamento desfeito.");
              void refresh();
            })
            .catch(() => {
              setFeedback("Não foi possível desfazer o lançamento.");
            });
        },
      },
    });
    void refresh();
  }

  return (
    <AppShell current="goals" email={email} onLogout={onLogout}>
      {feedback && (
        <Notice tone="success" onClose={() => setFeedback(null)}>
          {feedback}
        </Notice>
      )}
      {failure && (
        <Notice tone="danger" onClose={() => setFailure(null)}>
          {failure}
        </Notice>
      )}
      <PageHeader
        eyebrow="Objetivos financeiros"
        title="Metas"
        description="Metas mensais de aporte e reservas para objetivos específicos, sem misturar suas regras."
        actions={
          <Button
            onClick={() => {
              setFeedback(null);
              setNewGoal(true);
            }}
          >
            Nova meta
          </Button>
        }
      />
      {loading && (
        <div role="status" aria-busy="true" className={styles.loadingState}>
          <div className={styles.skeleton} />
          <div className={styles.skeleton} />
        </div>
      )}
      {error && (
        <Notice tone="danger">
          {error}{" "}
          <Button variant="text" onClick={() => void refresh()}>
            Tentar novamente
          </Button>
        </Notice>
      )}
      {!loading && !error && (
        <div className={styles.purposeGrid} aria-busy={busy || undefined}>
          <GoalSection
            onChangeContext={contextChanger(client, profile, refresh)}
            title="Metas de aporte"
            rule="Faça aportes de pelo menos o valor planejado a cada mês, como investimentos."
            envelopes={goals}
            onContribute={(envelope) => {
              setFeedback(null);
              setContribution(envelope);
            }}
            onManageParticipants={(envelope) => {
              setFeedback(null);
              setParticipantsTarget(envelope);
            }}
            onManageRecurring={(envelope) => {
              setFeedback(null);
              setRecurringTarget(envelope);
            }}
            onArchive={(envelope) => {
              setFeedback(null);
              setPendingArchive(envelope);
            }}
            onToggleWealthAllocation={(envelope) => {
              setFeedback(null);
              void toggleWealthAllocation(envelope);
            }}
            onResetGoal={resetGoal}
          />
          <GoalSection
            onChangeContext={contextChanger(client, profile, refresh)}
            title="Metas de acumulação"
            rule="Junte qualquer valor até alcançar o alvo. O saldo acumulado não reinicia no próximo mês."
            envelopes={targets}
            onContribute={(envelope) => {
              setFeedback(null);
              setContribution(envelope);
            }}
            onManageParticipants={(envelope) => {
              setFeedback(null);
              setParticipantsTarget(envelope);
            }}
            onManageRecurring={(envelope) => {
              setFeedback(null);
              setRecurringTarget(envelope);
            }}
            onArchive={(envelope) => {
              setFeedback(null);
              setPendingArchive(envelope);
            }}
            onToggleWealthAllocation={(envelope) => {
              setFeedback(null);
              void toggleWealthAllocation(envelope);
            }}
            onEditTarget={setEditingTarget}
          />
        </div>
      )}
      {!loading && !error && <BalanceSimulation envelopes={simulated} />}
      <Dialog open={newGoal} onClose={() => setNewGoal(false)} title="Nova meta">
        <EnvelopeForm
          initialPurpose="SAVINGS_TARGET"
          allowedPurposes={["GOAL", "SAVINGS_TARGET"]}
          onCancel={() => setNewGoal(false)}
          onSuccess={() => {
            setNewGoal(false);
            void refresh();
          }}
        />
      </Dialog>
      <Dialog
        open={contribution !== null}
        onClose={() => setContribution(null)}
        title={
          contribution
            ? `${contributionKind === "CONTRIBUTION" ? "Aportar" : "Registrar gasto"} em ${contribution.name}`
            : "Registrar lançamento"
        }
      >
        {contribution && (
          <ExpenseForm
            envelope={contribution}
            kind={contributionKind}
            onCancel={() => setContribution(null)}
            onSuccess={contributionSaved}
          />
        )}
      </Dialog>
      <Dialog
        open={!!recurringTarget}
        onClose={() => setRecurringTarget(null)}
        title={recurringTarget ? `Recorrências de ${recurringTarget.name}` : "Recorrências"}
      >
        {recurringTarget && (
          <RecurringEntriesPanel client={api} envelope={recurringTarget} onClose={() => setRecurringTarget(null)} />
        )}
      </Dialog>
      <Dialog
        open={!!participantsTarget}
        onClose={() => setParticipantsTarget(null)}
        title={participantsTarget ? `Participantes de ${participantsTarget.name}` : "Participantes"}
      >
        {participantsTarget && (
          <ParticipantsPanel
            client={api}
            envelopeId={participantsTarget.id}
            envelopeName={participantsTarget.name}
            onClose={() => setParticipantsTarget(null)}
          />
        )}
      </Dialog>
      <Dialog
        open={editingTarget !== null}
        onClose={() => setEditingTarget(null)}
        title={editingTarget ? `Editar alvo de ${editingTarget.name}` : "Editar alvo"}
      >
        {editingTarget && (
          <TargetForm
            envelope={editingTarget}
            onCancel={() => setEditingTarget(null)}
            onSuccess={() => {
              setEditingTarget(null);
              setFeedback("Alvo atualizado.");
              void refresh();
            }}
          />
        )}
      </Dialog>
      <ConfirmDialog
        open={!!pendingArchive}
        title={pendingArchive ? `Encerrar ${pendingArchive.name}?` : "Encerrar meta?"}
        message={ARCHIVE_MESSAGE}
        confirmLabel="Encerrar"
        onConfirm={() => void confirmArchive()}
        onCancel={() => setPendingArchive(null)}
      />
    </AppShell>
  );
}

function GoalSection({
  title,
  rule,
  envelopes,
  onContribute,
  onManageParticipants,
  onManageRecurring,
  onArchive,
  onToggleWealthAllocation,
  onResetGoal,
  onEditTarget,
  onChangeContext,
}: {
  title: string;
  rule: string;
  envelopes: EnvelopeDTO[];
  onContribute(envelope: EnvelopeDTO): void;
  onManageParticipants(envelope: EnvelopeDTO): void;
  onManageRecurring(envelope: EnvelopeDTO): void;
  onArchive(envelope: EnvelopeDTO): void;
  onToggleWealthAllocation(envelope: EnvelopeDTO): void;
  onResetGoal?: (envelope: EnvelopeDTO) => Promise<void>;
  onEditTarget?: (envelope: EnvelopeDTO) => void;
  onChangeContext?: (envelope: EnvelopeDTO) => Promise<void>;
}) {
  return (
    <section className={styles.purposeSection} aria-label={title}>
      <div className={styles.sectionHeader}>
        <h2>{title}</h2>
        <p>{rule}</p>
      </div>
      {envelopes.length === 0 ? (
        <p className={styles.emptyState} role="status">
          Nenhuma meta criada ainda.
        </p>
      ) : (
        <ul className={styles.envelopeList}>
          {envelopes.map((envelope) => (
            <EnvelopeCard
              key={envelope.id}
              envelope={envelope}
              onRegisterExpense={onContribute}
              onManageParticipants={onManageParticipants}
              onManageRecurring={onManageRecurring}
              onArchive={onArchive}
              onToggleWealthAllocation={onToggleWealthAllocation}
              onResetGoal={onResetGoal}
              onChangeContext={onChangeContext}
              onEditTarget={onEditTarget}
              variant="verbas"
            />
          ))}
        </ul>
      )}
    </section>
  );
}

function TargetForm({
  envelope,
  onCancel,
  onSuccess,
}: {
  envelope: EnvelopeDTO;
  onCancel(): void;
  onSuccess(): void;
}) {
  const { client } = useAuth();
  const [amount, setAmount] = useState(formatBRLInputMask(envelope.targetAmount?.amount ?? ""));
  const initialMonth = envelope.deadline?.targetMonth ?? "";
  const [month, setMonth] = useState(initialMonth);
  const currentMonth = currentMonthSaoPaulo();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  async function submit(event: React.FormEvent) {
    event.preventDefault();
    const plain = maskToPlain(amount);
    if (!/^\d{1,17}\.\d{2}$/.test(plain) || plain === "0.00") {
      setError("Informe um alvo maior que zero.");
      return;
    }
    setBusy(true);
    try {
      await createApiClient(client).updateEnvelope(envelope.id, {
        version: envelope.version,
        targetAmount: { amount: plain, currency: "BRL" },
        // Só vai quando muda: reenviar um prazo vencido não é necessário e "" remove.
        ...(month === initialMonth ? {} : { targetMonth: month }),
      });
      onSuccess();
    } catch (e) {
      setError(e instanceof ApiError && e.detail ? e.detail : "Não foi possível atualizar o alvo.");
    } finally {
      setBusy(false);
    }
  }
  return (
    <form className={styles.dialogForm} onSubmit={submit}>
      {error && <Notice tone="danger">{error}</Notice>}
      <Field id="target-amount" label="Valor total da meta (BRL)">
        <input
          inputMode="decimal"
          value={amount}
          onChange={(event) => setAmount(formatBRLInputMask(event.target.value))}
          required
        />
      </Field>
      <Field id="target-month" label="Prazo (opcional)" hint="Mês e ano (AAAA-MM). Deixe vazio para ficar sem prazo.">
        <input
          type="month"
          // Um prazo já vencido não pode travar a edição do alvo.
          min={initialMonth && initialMonth < currentMonth ? undefined : currentMonth}
          value={month}
          onChange={(event) => setMonth(event.target.value)}
        />
      </Field>
      <div className={styles.dialogFormActions}>
        <Button variant="secondary" onClick={onCancel} disabled={busy}>
          Cancelar
        </Button>
        <Button type="submit" busy={busy}>
          {busy ? "Salvando…" : "Salvar alvo"}
        </Button>
      </div>
    </form>
  );
}
