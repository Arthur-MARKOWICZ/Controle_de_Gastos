import { useState } from "react";
import { formatBRL, formatMoney } from "../../lib/money";
import { formatDateLabel, formatMonthLabel } from "../../lib/dates";
import { currencyOf } from "../../lib/travel";
import { ApiError } from "../../lib/api";
import type { EnvelopeDTO, LimitSpendingPaceRowDTO, TravelDTO } from "../../lib/api";
import { spendingPaceLabel } from "../../lib/spendingPace";
import { ActionMenu } from "../ui/ActionMenu";
import type { ActionMenuItem } from "../ui/ActionMenu";
import { Button } from "../ui/Button";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { ProgressBar } from "../ui/ProgressBar";
import { ProgressRing } from "../ui/ProgressRing";
import styles from "./EnvelopeCard.module.css";

type Props = {
  envelope: EnvelopeDTO;
  pace?: LimitSpendingPaceRowDTO | null;
  onRegisterExpense?: (envelope: EnvelopeDTO) => void;
  onManageParticipants?: (envelope: EnvelopeDTO) => void;
  /** Participante abre consentimento, divisão, acerto e seus pendentes (ADR-0041). */
  onManageSharing?: (envelope: EnvelopeDTO) => void;
  /** Proprietário abre a fila de gastos aguardando aprovação; sem ela, cai em Participantes. */
  onReviewApprovals?: (envelope: EnvelopeDTO) => void;
  onManageRecurring?: (envelope: EnvelopeDTO) => void;
  onArchive?: (envelope: EnvelopeDTO) => void;
  onEditTarget?: (envelope: EnvelopeDTO) => void;
  onEditAnnual?: (envelope: EnvelopeDTO) => void;
  onEditTravel?: (envelope: EnvelopeDTO) => void;
  onToggleWealthAllocation?: (envelope: EnvelopeDTO) => void;
  /** Move a verba entre Pessoal e Negócio e recarrega; rejeita se a API recusar. */
  onChangeContext?: (envelope: EnvelopeDTO) => Promise<void>;
  /** Reinicia a meta de aporte no servidor e recarrega os valores; rejeita se o servidor recusar. */
  onResetGoal?: (envelope: EnvelopeDTO) => Promise<void>;
  /** Mantido por compatibilidade; o estilo do card é único. */
  variant?: "dashboard" | "verbas";
};

export function isContributionPurpose(purpose: string) {
  return purpose === "GOAL" || purpose === "SAVINGS_TARGET";
}

function purposeLabel(purpose: string) {
  switch (purpose) {
    case "LIMIT": return "Limite de gasto";
    case "GOAL": return "Meta de aporte";
    case "FIXED": return "Compromisso fixo";
    case "SAVINGS_TARGET": return "Meta de acumulação";
    case "ANNUAL_EXPENSE": return "Gasto anual";
    case "TRAVEL": return "Viagem";
    default: return purpose;
  }
}

function travelStatus({ remainingAmount, exceededAmount }: TravelDTO) {
  if (!remainingAmount || !exceededAmount) return null;
  return exceededAmount.amount === "0.00"
    ? `Restam ${formatMoney(remainingAmount.amount, remainingAmount.currency)} do planejado`
    : `Passou ${formatMoney(exceededAmount.amount, exceededAmount.currency)} do planejado`;
}

function travelPeriod({ startDate, endDate }: TravelDTO) {
  if (startDate && endDate) return `${formatDateLabel(startDate)} a ${formatDateLabel(endDate)}`;
  if (startDate) return `A partir de ${formatDateLabel(startDate)}`;
  return endDate ? `Até ${formatDateLabel(endDate)}` : null;
}

export function EnvelopeCard({
  envelope,
  pace,
  onRegisterExpense,
  onManageParticipants,
  onManageSharing,
  onReviewApprovals,
  onManageRecurring,
  onArchive,
  onEditTarget,
  onEditAnnual,
  onEditTravel,
  onToggleWealthAllocation,
  onChangeContext,
  onResetGoal,
}: Props) {
  const [contextError, setContextError] = useState<string | null>(null);
  const [confirmingReset, setConfirmingReset] = useState(false);
  const [resetBusy, setResetBusy] = useState(false);
  const [resetResult, setResetResult] = useState<{ ok: boolean; text: string } | null>(null);
  const isTravel = envelope.purpose === "TRAVEL";
  const travel = isTravel ? envelope.travel : null;
  const currency = currencyOf(envelope);
  const goalProgress = envelope.purpose === "GOAL" ? envelope.goalProgress : null;
  const progressAmount = goalProgress?.plannedAmount ?? travel?.plannedAmount ?? (envelope.purpose === "SAVINGS_TARGET" ? envelope.targetAmount ?? envelope.baseAmount
    : envelope.purpose === "ANNUAL_EXPENSE" ? envelope.annualExpense?.annualAmount ?? envelope.baseAmount : envelope.baseAmount);
  const base = formatMoney(progressAmount.amount, currency);
  const financialAvailable = formatMoney(envelope.available.amount, currency);
  const available = formatMoney(goalProgress?.remainingAmount.amount ?? envelope.available.amount, currency);
  const baseNum = Number(progressAmount.amount);
  const availNum = Number(goalProgress?.remainingAmount.amount ?? envelope.available.amount);
  const rawPct = baseNum > 0 ? (availNum / baseNum) * 100 : 0;
  const pct = goalProgress?.percent ?? (baseNum > 0 ? Math.max(0, Math.min(100, Math.round(rawPct))) : 0);
  const spent = baseNum > 0 ? Math.max(0, Math.min(100, Math.round(((baseNum - availNum) / baseNum) * 100))) : 0;
  /** LIMIT, FIXED e viagem enchem conforme o mês é consumido; as demais naturezas, conforme o alvo avança. */
  const consumesPeriod = envelope.purpose === "LIMIT" || envelope.purpose === "FIXED" || isTravel;
  /** Viagem sem planejado não tem progresso. */
  const showsProgress = !isTravel || Boolean(travel?.plannedAmount);
  const progressValue = consumesPeriod ? spent : pct;
  const ringValue = envelope.isNegative ? 100 : Math.max(0, Math.min(100, progressValue));

  let status: string | null;
  if (isTravel) {
    status = travel ? travelStatus(travel) : null;
  } else if (envelope.isNegative) {
    status = `Saldo negativo ${financialAvailable}`;
  } else if (envelope.purpose === "LIMIT") {
    status = availNum === baseNum ? `${available} disponíveis` : `${available} restantes · ${spent}% usado`;
    if (pace) {
      status = `${status} · ${spendingPaceLabel(pace)}`;
    }
  } else if (envelope.purpose === "GOAL") {
    const contributed = goalProgress ? formatBRL(goalProgress.contributedAmount.amount) : null;
    status = envelope.role === "PARTICIPANT" ? `Compartilhada · ${pct}%` : availNum > 0
      ? `Faltam ${available} · ${pct}% concluído${contributed ? ` · ${contributed} aportados` : ""}`
      : `${pct}% · Meta atingida`;
  } else if (envelope.purpose === "FIXED") {
    status = envelope.isNegative ? `Descoberto ${available}` : `${available} a pagar · ${spent}% pago`;
    if (envelope.role === "PARTICIPANT") status = `Compartilhada · ${status}`;
  } else if (envelope.purpose === "SAVINGS_TARGET") {
    const remaining = Math.max(0, baseNum - availNum);
    status = availNum >= baseNum
      ? "Meta alcançada · continue aportando ou encerre quando quiser"
      : `${pct}% concluído · faltam ${formatBRL(remaining.toFixed(2))}`;
  } else if (envelope.purpose === "ANNUAL_EXPENSE") {
    const annual = envelope.annualExpense;
    const due = annual ? `${String(annual.dueDay).padStart(2, "0")}/${String(annual.dueMonth).padStart(2, "0")}` : "—";
    status = annual?.fundingMode === "ONE_TIME"
      ? `Pagamento único em ${due} · registre o gasto quando ocorrer`
      : `${pct}% reservado · vencimento em ${due}`;
  } else {
    status = envelope.role === "PARTICIPANT" ? "Compartilhada · Participante" : `${available} disponíveis`;
  }

  const deadline = envelope.deadline;
  let deadlineText: string | null = travel ? travelPeriod(travel) : null;
  if (deadline) {
    const until = formatMonthLabel(deadline.targetMonth);
    deadlineText = deadline.status === "OVERDUE"
      ? `Prazo vencido em ${until}`
      : deadline.status === "OPEN" && deadline.monthlyRequired
        ? `Faltam ${formatBRL(deadline.monthlyRequired.amount)} por mês até ${until}`
        : `Prazo: ${until}`;
  }

  const registerActionLabel =
    envelope.role === "OWNER" && isContributionPurpose(envelope.purpose) ? "Aportar" : "Registrar gasto";

  const isOwner = envelope.role === "OWNER";
  const pending = envelope.pendingApprovalCount ?? 0;
  const openApprovals = onReviewApprovals ?? onManageParticipants;
  const menuItems: ActionMenuItem[] = [];
  if (onManageParticipants && isOwner) {
    menuItems.push({
      key: "participants",
      label: "Participantes",
      ariaLabel: `Participantes de ${envelope.name}`,
      onClick: () => onManageParticipants(envelope),
    });
  }
  if (onManageSharing && !isOwner) {
    menuItems.push({
      key: "sharing",
      label: envelope.participantProfile === "DEPENDENT" ? "Meus gastos" : "Divisão e acerto",
      ariaLabel: `Compartilhamento de ${envelope.name}`,
      onClick: () => onManageSharing(envelope),
    });
  }
  if (onManageRecurring && isOwner && !isTravel) {
    menuItems.push({
      key: "recurring",
      label: "Recorrências",
      ariaLabel: `Recorrências de ${envelope.name}`,
      onClick: () => onManageRecurring(envelope),
    });
  }
  if (onEditTarget && envelope.purpose === "SAVINGS_TARGET" && isOwner) {
    menuItems.push({
      key: "target",
      label: "Editar alvo",
      ariaLabel: `Editar alvo de ${envelope.name}`,
      onClick: () => onEditTarget(envelope),
    });
  }
  if (onEditAnnual && envelope.purpose === "ANNUAL_EXPENSE" && isOwner) {
    menuItems.push({
      key: "annual",
      label: "Editar",
      ariaLabel: `Editar gasto anual ${envelope.name}`,
      onClick: () => onEditAnnual(envelope),
    });
  }
  if (onEditTravel && isTravel && isOwner) {
    menuItems.push({
      key: "travel",
      label: "Editar",
      ariaLabel: `Editar ${envelope.name}`,
      onClick: () => onEditTravel(envelope),
    });
  }
  if (onResetGoal && isOwner && goalProgress && Number(goalProgress.remainingAmount.amount) > 0) {
    menuItems.push({
      key: "reset-goal",
      label: "Reiniciar meta",
      ariaLabel: `Reiniciar meta ${envelope.name}`,
      onClick: () => { setResetResult(null); setConfirmingReset(true); },
    });
  }
  if (onToggleWealthAllocation && isOwner && !isTravel) {
    menuItems.push({
      key: "wealth",
      label: envelope.wealthAllocation ? "Tratar como consumo" : "Marcar como patrimônio",
      ariaLabel: envelope.wealthAllocation
        ? `Tratar ${envelope.name} como consumo`
        : `Marcar ${envelope.name} como alocação de patrimônio`,
      onClick: () => onToggleWealthAllocation(envelope),
    });
  }
  if (onChangeContext && isOwner && !envelope.system) {
    const target = envelope.context === "BUSINESS" ? "Pessoal" : "Negócio";
    menuItems.push({
      key: "context",
      label: `Mover para ${target}`,
      ariaLabel: `Mover ${envelope.name} para ${target}`,
      onClick: () => void changeContext(),
    });
  }
  if (onArchive && isOwner) {
    menuItems.push({
      key: "archive",
      label: "Encerrar",
      ariaLabel: `Encerrar ${envelope.name}`,
      danger: true,
      onClick: () => onArchive(envelope),
    });
  }

  async function changeContext() {
    setContextError(null);
    try {
      await onChangeContext?.(envelope);
    } catch (e) {
      if (e instanceof ApiError && e.code === "allocation.exceeds_income") {
        setContextError(`Sem renda disponível para trazer a verba ao orçamento pessoal${e.excess ? ` (faltam ${formatBRL(e.excess)})` : ""}.`);
      } else {
        setContextError(e instanceof ApiError && e.detail ? e.detail : "Não foi possível mudar o contexto.");
      }
    }
  }

  async function confirmReset() {
    if (!onResetGoal) return;
    setResetBusy(true);
    try {
      await onResetGoal(envelope);
      setResetResult({ ok: true, text: `Meta reiniciada: ${envelope.name} volta a contar a partir deste mês.` });
    } catch (e) {
      setResetResult({
        ok: false,
        text: e instanceof ApiError && e.status === 409
          ? "Nada pendente a reiniciar."
          : "Não foi possível reiniciar a meta.",
      });
    } finally {
      setResetBusy(false);
      setConfirmingReset(false);
    }
  }

  // Dependente não vê saldo nem metas (ADR-0041): só registra gastos e acompanha os próprios.
  if (envelope.participantProfile === "DEPENDENT") {
    return (
      <li className={styles.card}>
        <div className={styles.cardTop}>
          <div className={styles.envelopeHeading}>
            <div className={styles.titleRow}>
              <h3>{envelope.name}</h3>
              <span className={`${styles.badge} ${styles.badgeShared}`}>Compartilhada</span>
            </div>
          </div>
        </div>
        <p className={styles.statusText}>Você registra gastos nesta verba e acompanha os seus lançamentos.</p>
        <div className={styles.cardActions}>
          {onRegisterExpense && (
            <Button onClick={() => onRegisterExpense(envelope)} aria-label={`Registrar gasto em ${envelope.name}`}>
              Registrar gasto
            </Button>
          )}
          {menuItems.length > 0 && <ActionMenu ariaLabel={`Mais ações de ${envelope.name}`} items={menuItems} />}
        </div>
      </li>
    );
  }

  return (
    <li className={styles.card} data-negative={envelope.isNegative ? "true" : undefined}>
      <div className={styles.cardTop}>
        {showsProgress && <div
          className={styles.ringWrap}
          data-negative={envelope.isNegative ? "true" : undefined}
          aria-hidden="true"
        >
          <ProgressRing
            value={ringValue}
            purpose={envelope.purpose}
            negative={envelope.isNegative}
            size={36}
          />
          <span className={styles.ringLabel}>{envelope.isNegative ? "!" : `${ringValue}%`}</span>
        </div>}

        <div className={styles.envelopeHeading}>
          <div className={styles.titleRow}>
            <h3>{envelope.name}</h3>
            <span className={styles.purposePill} data-purpose={envelope.purpose}>
              {purposeLabel(envelope.purpose)}
            </span>
          </div>
          <div className={styles.envelopeValue}>
            <strong data-negative={envelope.isNegative ? "true" : undefined}>
              {travel?.spentAmount ? formatMoney(travel.spentAmount.amount, currency)
                : goalProgress ? `Faltam ${available}` : available}
            </strong>
            <span>{goalProgress ? `meta acumulada ${base}` : showsProgress ? `de ${base}` : "gastos na viagem"}</span>
          </div>
        </div>
      </div>

      {showsProgress && (
        <ProgressBar
          label={`Progresso de ${envelope.name}`}
          value={progressValue}
          purpose={envelope.purpose}
          negative={envelope.isNegative}
          valueText={envelope.isNegative ? status ?? undefined : undefined}
        />
      )}

      {status && (
        <p
          className={styles.statusText}
          data-negative={envelope.isNegative ? "true" : undefined}
          role={envelope.isNegative ? "alert" : undefined}
        >
          {status}
        </p>
      )}
      {deadlineText && <p className={styles.statusText}>{deadlineText}</p>}

      <div className={styles.cardActions}>
        {(envelope.role === "PARTICIPANT" || envelope.shared) && (
          <span className={`${styles.badge} ${styles.badgeShared}`}>Compartilhada</span>
        )}
        {isOwner && pending > 0 && openApprovals && (
          <Button variant="text" onClick={() => openApprovals(envelope)}>
            {pending} aguardando aprovação
          </Button>
        )}
        {onRegisterExpense && (
          <Button
            onClick={() => onRegisterExpense(envelope)}
            aria-label={`${registerActionLabel} em ${envelope.name}`}
          >
            {registerActionLabel}
          </Button>
        )}
        {menuItems.length > 0 && (
          <ActionMenu
            ariaLabel={`Mais ações de ${envelope.name}`}
            items={menuItems}
          />
        )}
      </div>

      {contextError && <p className={styles.statusText} role="alert">{contextError}</p>}
      {resetResult && (
        <p
          className={styles.statusText}
          role={resetResult.ok ? "status" : "alert"}
        >
          {resetResult.text}
        </p>
      )}
      <ConfirmDialog
        open={confirmingReset}
        title="Reiniciar meta"
        message="O pendente acumulado será descartado e a meta volta a contar a partir deste mês. Os lançamentos anteriores são mantidos."
        confirmLabel="Reiniciar"
        busy={resetBusy}
        onConfirm={() => void confirmReset()}
        onCancel={() => setConfirmingReset(false)}
      />
    </li>
  );
}
