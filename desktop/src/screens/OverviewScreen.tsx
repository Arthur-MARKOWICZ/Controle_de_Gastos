import { useCallback, useEffect, useState } from "react";
import { Plus, WarningCircle } from "@phosphor-icons/react";
import { Amount } from "../components/Amount";
import { ExtraIncomePanel } from "../components/ExtraIncomePanel";
import { MonthSelector } from "../components/MonthSelector";
import { PendingOccurrences } from "../components/PendingOccurrences";
import { useExpenseCapture } from "../components/useExpenseCapture";
import { dismissAlert, listAlerts } from "../lib/api";
import { IpcError } from "../lib/ipc";
import { spendingPaceLabel } from "../lib/spendingPace";
import { useLimitSpendingPace } from "../lib/use-limit-spending-pace";
import { useSummary } from "../lib/use-summary";
import type { Alert } from "../lib/types";
import styles from "./Screens.module.css";

export type ScreenProps = {
  month: string;
  onMonthChange: (month: string) => void;
  revision: number;
  onRegistered: () => void;
  onAuthRequired: () => void;
};

/**
 * Mapa do mês: renda, alocado, não alocado e alertas (saldo negativo e verba compartilhada).
 *
 * Os totais vêm de `GET /api/v1/ledger/summary` como strings decimais; o
 * cliente não recalcula nada (ADR-006, ADR-0029).
 */
export function OverviewScreen({
  month,
  onMonthChange,
  revision,
  onRegistered,
  onAuthRequired,
}: ScreenProps) {
  const { state } = useSummary(month, revision, onAuthRequired);
  const paceById = useLimitSpendingPace(month, revision);
  const envelopes = state.kind === "ready" ? state.summary.envelopes : [];
  const { openQuick, dialog, toast, hasSpendable } = useExpenseCapture(envelopes, onRegistered);
  const paceRows = Object.values(paceById);

  const [alerts, setAlerts] = useState<Alert[]>([]);
  const [alertError, setAlertError] = useState<string | null>(null);
  const [alertRevision, setAlertRevision] = useState(0);

  useEffect(() => {
    let active = true;
    listAlerts()
      .then((reply) => {
        if (active) {
          setAlerts(reply.items);
          setAlertError(null);
        }
      })
      .catch((error: Error) => {
        if (!active) return;
        if (error instanceof IpcError && error.authRequired) {
          onAuthRequired();
          return;
        }
        setAlertError(error.message);
      });
    return () => {
      active = false;
    };
  }, [alertRevision, revision, onAuthRequired]);

  const handleDismiss = useCallback(async (id: string) => {
    setAlertError(null);
    try {
      await dismissAlert(id);
      // Recarrega a lista: a API decide o que continua ativo.
      setAlertRevision((n) => n + 1);
    } catch (error) {
      // Recusa da API mantém o alerta visível, sem afirmar que foi dispensado.
      setAlertError(
        error instanceof Error
          ? `O alerta não foi dispensado: ${error.message}`
          : "O alerta não foi dispensado.",
      );
    }
  }, []);

  return (
    <div className={styles.screen}>
      <header className={styles.header}>
        <h1 className={styles.title}>Visão geral</h1>
        <div style={{ display: "flex", alignItems: "center", gap: "0.75rem", flexWrap: "wrap" }}>
          {hasSpendable ? (
            <button className={styles.rowAction} type="button" onClick={openQuick}>
              <Plus size={20} aria-hidden />
              Registrar gasto
            </button>
          ) : null}
          <MonthSelector month={month} onChange={onMonthChange} />
        </div>
      </header>

      {state.kind === "loading" ? <p role="status">Carregando o resumo…</p> : null}
      {state.kind === "error" ? (
        <p className={styles.error} role="alert">
          {state.message}
        </p>
      ) : null}

      {state.kind === "ready" ? (
        <section className={styles.cards} aria-label="Resumo do mês">
          <div className={styles.card}>
            <p className={styles.cardLabel}>Renda do mês</p>
            {state.summary.income ? (
              <Amount
                className={styles.cardValue}
                plain={state.summary.income.amount}
              />
            ) : (
              <>
                {/* Sem renda configurada não se inventa "0.00". */}
                <p className={styles.cardValue}>—</p>
                <p className={styles.cardNote}>
                  Renda não configurada neste mês. Configure na web.
                </p>
              </>
            )}
          </div>
          <div className={styles.card}>
            <p className={styles.cardLabel}>Alocado em verbas</p>
            <Amount
              className={styles.cardValue}
              plain={state.summary.allocated.amount}
            />
          </div>
          <div className={styles.card}>
            <p className={styles.cardLabel}>Não alocado</p>
            <Amount
              className={styles.cardValue}
              plain={state.summary.unallocated.amount}
            />
          </div>
        </section>
      ) : null}

      <ExtraIncomePanel month={month} onChanged={onRegistered} onAuthRequired={onAuthRequired} />

      {/* Confirmar recorrência recarrega o resumo pelo mesmo caminho do gasto manual. */}
      <PendingOccurrences onChanged={onRegistered} onAuthRequired={onAuthRequired} revision={revision} />

      {paceRows.length > 0 ? (
        <section aria-labelledby="titulo-ritmo">
          <h2 className={styles.sectionTitle} id="titulo-ritmo">
            Ritmo das verbas de limite
          </h2>
          <ul className={styles.alerts}>
            {paceRows.map((pace) => (
              <li className={styles.alert} key={pace.envelopeId}>
                <span className={styles.alertText}>
                  <strong>{pace.name}</strong>
                  {" — "}
                  {spendingPaceLabel(pace)}
                </span>
              </li>
            ))}
          </ul>
        </section>
      ) : null}

      <section aria-labelledby="titulo-alertas">
        <h2 className={styles.sectionTitle} id="titulo-alertas">
          Alertas
        </h2>

        {alertError ? (
          <p className={styles.error} role="alert">
            {alertError}
          </p>
        ) : null}

        {alerts.length === 0 ? (
          <p className={styles.cardNote}>Nenhum alerta ativo.</p>
        ) : (
          <ul className={styles.alerts}>
            {alerts.map((alert) => (
              <li className={styles.alert} key={alert.id}>
                <WarningCircle className={styles.alertIcon} size={20} aria-hidden />
                <span className={styles.alertText}>
                  {alertText(alert)}
                </span>
                <button
                  className={styles.alertAction}
                  type="button"
                  onClick={() => void handleDismiss(alert.id)}
                >
                  Dispensar
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>

      {state.kind === "ready" && envelopes.length > 0 ? (
        <p className={styles.cardNote}>
          <Plus size={20} aria-hidden /> Use Ctrl+N para registrar um gasto.
        </p>
      ) : null}

      {dialog}
      {toast}
    </div>
  );
}

function alertText({ type, envelopeName, envelopePurpose, referenceMonth }: Alert): string {
  const where = `${envelopeName} (${referenceMonth})`;
  switch (type) {
    case "SHARED_EXPENSE":
      return `Novo gasto em verba compartilhada: ${where}.`;
    case "PRICE_INCREASE":
      return `Reajuste em uma assinatura da verba ${where}.`;
    case "BILL_DUE":
      return `Conta a vencer na verba ${where}.`;
    // Avisos do negócio não têm verba (ADR-0049).
    case "MEI_LIMIT":
      return "Seu faturamento está perto ou acima do limite anual do MEI.";
    case "DAS_DUE":
      return `O DAS de ${referenceMonth} ainda não está marcado como pago.`;
    default:
      return envelopePurpose === "TRAVEL"
        ? `A viagem ${envelopeName} passou do planejado. O registro do gasto não foi bloqueado.`
        : `A verba ${envelopeName} está com saldo negativo em ${referenceMonth}.`;
  }
}
