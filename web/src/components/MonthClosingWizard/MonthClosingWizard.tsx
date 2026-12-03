"use client";

import { FormEvent, type ReactNode, useMemo, useState } from "react";
import {
  ApiError,
  type ApiClient,
  type EnvelopeDTO,
  type MonthClosingDTO,
  type MonthClosingSignalDTO,
} from "../../lib/api";
import { formatMonthLabel } from "../../lib/dates";
import { formatBRL, formatBRLInputMask, isValidBRL, maskToPlain } from "../../lib/money";
import {
  isMonthClosingContributionPurpose,
  monthClosingSignalLabel,
  monthClosingSignalTone,
} from "../../lib/month-closing";
import { Button } from "../ui/Button";
import { Dialog } from "../ui/Dialog";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import styles from "./MonthClosingWizard.module.css";

type Step = "resumo" | "estouros" | "decisao";
type DecisionMode = "choose" | "aporte" | "permanente" | "transformar";

type Props = {
  client: ApiClient;
  closing: MonthClosingDTO;
  /** Verbas próprias do titular (para destinos de aporte / ajuste de base). */
  envelopes: EnvelopeDTO[];
  onDismissed(): void;
};

const LIMIT_UNUSED_COPY =
  "Isso indica que você gastou menos que o limite neste mês. O limite não guarda saldo para o mês seguinte — você pode transformar essa economia em um aporte numa meta.";

function firstStep(closing: MonthClosingDTO): Step {
  return "resumo";
}

function nextAfterResumo(closing: MonthClosingDTO): Step {
  return closing.overruns.length > 0 ? "estouros" : "decisao";
}

function stepTitle(step: Step, monthLabel: string): string {
  switch (step) {
    case "resumo":
      return `Fechamento de ${monthLabel}`;
    case "estouros":
      return "Estouros do mês";
    case "decisao":
      return "O que fazer com a sobra";
  }
}

function SignalRow({
  signal,
  action,
}: {
  signal: MonthClosingSignalDTO;
  action?: ReactNode;
}) {
  const tone = monthClosingSignalTone(signal.kind);
  const label = monthClosingSignalLabel(signal.kind);
  return (
    <li className={styles.signal} data-tone={tone} data-kind={signal.kind}>
      <span className={styles.signalLabel}>{label}</span>
      <div className={styles.signalMeta}>
        <span>{signal.name ?? "Portfólio"}</span>
        <strong>{formatBRL(signal.amount)}</strong>
      </div>
      {signal.kind === "LIMIT_UNUSED" && (
        <p className={styles.hint}>{LIMIT_UNUSED_COPY}</p>
      )}
      {action}
    </li>
  );
}

/**
 * Wizard guiado do ritual de fechamento: resumo consumi/apliquei → estouros → decisão.
 * “Manter” faz só POST ack (sem CONTRIBUTION).
 */
export function MonthClosingWizard({ client, closing, envelopes, onDismissed }: Props) {
  const monthLabel = formatMonthLabel(closing.month);
  const [step, setStep] = useState<Step>(() => firstStep(closing));
  const [mode, setMode] = useState<DecisionMode>("choose");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [envelopeId, setEnvelopeId] = useState("");
  const [amountMask, setAmountMask] = useState("");
  const [baseMask, setBaseMask] = useState("");
  const [transformSource, setTransformSource] = useState<MonthClosingSignalDTO | null>(null);

  const contributionTargets = useMemo(
    () =>
      envelopes.filter(
        (e) => e.role === "OWNER" && !e.archivedAt && isMonthClosingContributionPurpose(e.purpose),
      ),
    [envelopes],
  );

  const ownedForBase = useMemo(
    () => envelopes.filter((e) => e.role === "OWNER" && !e.archivedAt),
    [envelopes],
  );

  async function acknowledge() {
    setBusy(true);
    setError(null);
    try {
      await client.acknowledgeMonthClosing(closing.month);
      onDismissed();
    } catch (err) {
      setError(err instanceof ApiError && err.detail ? err.detail : "Não foi possível registrar o fechamento.");
    } finally {
      setBusy(false);
    }
  }

  async function submitActions(body: Parameters<ApiClient["postMonthClosingActions"]>[1]) {
    setBusy(true);
    setError(null);
    try {
      await client.postMonthClosingActions(closing.month, body);
      onDismissed();
    } catch (err) {
      setError(err instanceof ApiError && err.detail ? err.detail : "Não foi possível aplicar as ações.");
    } finally {
      setBusy(false);
    }
  }

  function openAporte(prefillAmount?: string, prefillEnvelopeId?: string) {
    setMode("aporte");
    setError(null);
    setAmountMask(prefillAmount ? formatBRLInputMask(prefillAmount.replace(".", "")) : "");
    setEnvelopeId(prefillEnvelopeId ?? contributionTargets[0]?.id ?? "");
  }

  function openTransform(signal: MonthClosingSignalDTO) {
    setTransformSource(signal);
    setMode("transformar");
    setError(null);
    setAmountMask(formatBRLInputMask(signal.amount.replace(".", "")));
    setEnvelopeId(contributionTargets[0]?.id ?? "");
  }

  function openPermanente() {
    setMode("permanente");
    setError(null);
    const first = ownedForBase[0];
    setEnvelopeId(first?.id ?? "");
    setBaseMask(first ? formatBRLInputMask(first.baseAmount.amount.replace(".", "")) : "");
  }

  function onSelectBaseEnvelope(id: string) {
    setEnvelopeId(id);
    const env = ownedForBase.find((e) => e.id === id);
    if (env) setBaseMask(formatBRLInputMask(env.baseAmount.amount.replace(".", "")));
  }

  function submitAporte(event: FormEvent) {
    event.preventDefault();
    const amount = maskToPlain(amountMask);
    if (!envelopeId || !amount || !isValidBRL(amount) || amount === "0.00") {
      setError("Informe um valor positivo e uma verba de destino.");
      return;
    }
    void submitActions({ contributions: [{ envelopeId, amount }] });
  }

  function submitPermanente(event: FormEvent) {
    event.preventDefault();
    const newBaseAmount = maskToPlain(baseMask);
    const env = ownedForBase.find((e) => e.id === envelopeId);
    if (!env || !newBaseAmount || !isValidBRL(newBaseAmount)) {
      setError("Informe a verba e o novo valor de base.");
      return;
    }
    void submitActions({
      baseAdjustments: [{ envelopeId: env.id, newBaseAmount, version: env.version }],
    });
  }

  const open = true;

  return (
    <Dialog
      open={open}
      onClose={() => {
        if (!busy) void acknowledge();
      }}
      title={stepTitle(step, monthLabel)}
      variant="modal"
    >
      <div className={styles.wizard} data-testid="month-closing-wizard">
        <ol className={styles.steps} aria-label="Passos do fechamento">
          <li data-active={step === "resumo" ? "true" : undefined}>1. Resumo</li>
          {closing.overruns.length > 0 && (
            <li data-active={step === "estouros" ? "true" : undefined}>2. Estouros</li>
          )}
          <li data-active={step === "decisao" ? "true" : undefined}>
            {closing.overruns.length > 0 ? "3" : "2"}. Decisão
          </li>
        </ol>

        {error && <Notice tone="danger">{error}</Notice>}

        {step === "resumo" && (
          <>
            <p className={styles.lead}>
              Veja o que você consumiu e o que aplicou em {monthLabel} antes de decidir o que fazer com a sobra.
            </p>
            <dl className={styles.summaryGrid} aria-label="Resumo consumi e apliquei">
              <div>
                <dt>Renda</dt>
                <dd>{formatBRL(closing.summary.income)}</dd>
              </div>
              <div>
                <dt>Consumi</dt>
                <dd>{formatBRL(closing.summary.expenses)}</dd>
              </div>
              <div>
                <dt>Apliquei</dt>
                <dd>{formatBRL(closing.summary.applied)}</dd>
              </div>
              <div>
                <dt>Saldo líquido</dt>
                <dd>{formatBRL(closing.summary.netBalance)}</dd>
              </div>
            </dl>
            <div className={styles.actions}>
              <Button onClick={() => setStep(nextAfterResumo(closing))}>Continuar</Button>
              <Button variant="secondary" busy={busy} onClick={() => void acknowledge()}>
                Manter o plano
              </Button>
            </div>
          </>
        )}

        {step === "estouros" && (
          <>
            <p className={styles.lead}>Estas verbas ficaram negativas no mês fechado.</p>
            <ul className={styles.list} aria-label="Estouros">
              {closing.overruns.map((item) => (
                <li key={item.envelopeId} className={styles.overrun}>
                  <span>
                    <strong>{item.name}</strong>
                    {" · "}
                    {item.purpose === "LIMIT" ? "Limite" : "Fixo"}
                  </span>
                  <strong>{formatBRL(item.amount)}</strong>
                </li>
              ))}
            </ul>
            <div className={styles.actions}>
              <Button onClick={() => setStep("decisao")}>Continuar</Button>
              <Button variant="secondary" busy={busy} onClick={() => void acknowledge()}>
                Manter o plano
              </Button>
            </div>
          </>
        )}

        {step === "decisao" && mode === "choose" && (
          <>
            <p className={styles.lead}>
              Sinais de sobra do mês. Um aporte pontual não reduz o “não alocado” do plano — use tornar permanente
              se quiser mudar a base mensal.
            </p>
            {closing.signals.length === 0 ? (
              <p className={styles.hint}>Nenhum sinal de sobra neste fechamento.</p>
            ) : (
              <ul className={styles.list} aria-label="Sinais de sobra">
                {closing.signals.map((signal, index) => (
                  <SignalRow
                    key={`${signal.kind}-${signal.envelopeId ?? "portfolio"}-${index}`}
                    signal={signal}
                    action={
                      signal.kind === "LIMIT_UNUSED" && contributionTargets.length > 0 ? (
                        <Button
                          variant="text"
                          onClick={() => openTransform(signal)}
                        >
                          Transformar em aporte
                        </Button>
                      ) : undefined
                    }
                  />
                ))}
              </ul>
            )}
            <div className={styles.actions}>
              <Button
                onClick={() => openAporte()}
                disabled={contributionTargets.length === 0}
              >
                Aporte pontual
              </Button>
              <Button variant="secondary" onClick={openPermanente} disabled={ownedForBase.length === 0}>
                Tornar permanente no plano
              </Button>
              <Button variant="text" busy={busy} onClick={() => void acknowledge()}>
                Manter o plano
              </Button>
            </div>
          </>
        )}

        {step === "decisao" && (mode === "aporte" || mode === "transformar") && (
          <form className={styles.form} onSubmit={submitAporte} noValidate>
            <p className={styles.lead}>
              {mode === "transformar" && transformSource
                ? `Registrar aporte pontual de ${formatBRL(transformSource.amount)} a partir da economia em ${transformSource.name ?? "limite"}.`
                : "Registrar um aporte pontual numa verba que acumula (meta, poupança ou anual)."}
            </p>
            {mode === "transformar" && (
              <p className={styles.hint}>{LIMIT_UNUSED_COPY}</p>
            )}
            <Field id="closing-aporte-envelope" label="Verba de destino">
              <select
                value={envelopeId}
                onChange={(e) => setEnvelopeId(e.target.value)}
                required
              >
                {contributionTargets.map((env) => (
                  <option key={env.id} value={env.id}>
                    {env.name}
                  </option>
                ))}
              </select>
            </Field>
            <Field id="closing-aporte-amount" label="Valor (BRL)">
              <input
                inputMode="numeric"
                autoComplete="off"
                value={amountMask}
                onChange={(e) => setAmountMask(formatBRLInputMask(e.target.value))}
                required
              />
            </Field>
            <div className={styles.actions}>
              <Button type="submit" busy={busy}>
                Confirmar aporte
              </Button>
              <Button
                type="button"
                variant="secondary"
                disabled={busy}
                onClick={() => {
                  setMode("choose");
                  setTransformSource(null);
                  setError(null);
                }}
              >
                Voltar
              </Button>
            </div>
          </form>
        )}

        {step === "decisao" && mode === "permanente" && (
          <form className={styles.form} onSubmit={submitPermanente} noValidate>
            <p className={styles.lead}>
              Altera a base mensal da verba no plano. A soma das bases precisa caber na renda.
            </p>
            <Field id="closing-base-envelope" label="Verba">
              <select
                value={envelopeId}
                onChange={(e) => onSelectBaseEnvelope(e.target.value)}
                required
              >
                {ownedForBase.map((env) => (
                  <option key={env.id} value={env.id}>
                    {env.name} (atual {formatBRL(env.baseAmount.amount)})
                  </option>
                ))}
              </select>
            </Field>
            <Field id="closing-base-amount" label="Nova base (BRL)">
              <input
                inputMode="numeric"
                autoComplete="off"
                value={baseMask}
                onChange={(e) => setBaseMask(formatBRLInputMask(e.target.value))}
                required
              />
            </Field>
            <div className={styles.actions}>
              <Button type="submit" busy={busy} variant="secondary">
                Confirmar alteração permanente
              </Button>
              <Button
                type="button"
                variant="text"
                disabled={busy}
                onClick={() => {
                  setMode("choose");
                  setError(null);
                }}
              >
                Voltar
              </Button>
            </div>
          </form>
        )}
      </div>
    </Dialog>
  );
}
