"use client";

import { useState } from "react";
import { useAuth } from "../../auth/auth-context";
import { createApiClient, ApiError, type CurrencyCode, type EnvelopeDTO } from "../../lib/api";
import { amountLabel, formatBRLInputMask, formatMoney, maskToPlain, subtractBRL } from "../../lib/money";
import { currencyOf, hasBalance } from "../../lib/travel";
import { todaySaoPaulo } from "../../lib/dates";
import { focusField } from "../../lib/form-errors";
import { Button } from "../ui/Button";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import styles from "../EnvelopeForm/EnvelopeForm.module.css";

export type ExpenseResult = {
  entryId: string;
  targetJustReached: boolean;
  balanceAfter: string | null;
};

type Props = {
  envelope: EnvelopeDTO;
  kind?: "EXPENSE" | "CONTRIBUTION";
  onSuccess(result: ExpenseResult): void;
  onCancel(): void;
};

function isOverdrawn(balanceAfter: string | null) {
  return balanceAfter?.startsWith("-") ?? false;
}

export function overdraftNotice({ balanceAfter }: ExpenseResult, currency: CurrencyCode = "BRL", travel = false) {
  if (!balanceAfter || !isOverdrawn(balanceAfter)) return "";
  return travel
    ? ". A viagem vai passar do planejado"
    : `. A verba ficou com saldo negativo de ${formatMoney(balanceAfter, currency)}`;
}

/** Saldo previsto depois do gasto; nulo quando a verba não tem saldo para mostrar. */
export function balanceAfterExpense(envelope: EnvelopeDTO, amountMask: string): string | null {
  return hasBalance(envelope) ? subtractBRL(envelope.available.amount, maskToPlain(amountMask)) : null;
}

/** Prévia do saldo; na viagem, o que resta do planejado. */
export function BalancePreview({ envelope, balanceAfter }: { envelope: EnvelopeDTO; balanceAfter: string }) {
  const travel = envelope.purpose === "TRAVEL";
  return (
    <>
      <p>
        {travel ? "Restante do planejado após o gasto: " : "Saldo após o gasto: "}
        {formatMoney(balanceAfter, currencyOf(envelope))}
      </p>
      {isOverdrawn(balanceAfter) && (
        <p>
          {travel ? "A viagem vai passar do planejado." : "A verba ficará com saldo negativo."} O registro continua permitido.
        </p>
      )}
    </>
  );
}

export function ExpenseForm({ envelope, kind = "EXPENSE", onSuccess, onCancel }: Props) {
  const { client } = useAuth();
  const api = createApiClient(client);
  const [amountMask, setAmountMask] = useState("");
  const [occurredAt, setOccurredAt] = useState(todaySaoPaulo());
  const [description, setDescription] = useState("");
  const [awaitingApproval, setAwaitingApproval] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<"amount" | "description", string>>>({});

  /** Erro de um campo: mensagem junto do controle, foco nele, sem Notice no topo. */
  function failField(field: "amount" | "description", id: string, message: string) {
    setFieldErrors({ [field]: message });
    focusField(id);
  }

  const currency = currencyOf(envelope);
  const balanceAfter = kind === "EXPENSE" ? balanceAfterExpense(envelope, amountMask) : null;
  const overdrawn = isOverdrawn(balanceAfter);

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setFieldErrors({});
    const plain = maskToPlain(amountMask);
    if (!plain || !/^\d{1,17}\.\d{2}$/.test(plain)) { failField("amount", "expense-amount", "Valor deve ter duas casas decimais"); return; }
    if (plain === "0.00") { failField("amount", "expense-amount", "Valor deve ser positivo"); return; }
    if (description.length > 140) { failField("description", "expense-desc", "Descrição até 140 caracteres"); return; }
    setBusy(true);
    try {
      const entry = await api.createEntry(envelope.id, { kind, amount: { amount: plain, currency }, occurredAt, description: description.trim() || null });
      if ("status" in entry) { setAwaitingApproval(true); return; }
      onSuccess({ entryId: entry.id, targetJustReached: entry.targetJustReached ?? false, balanceAfter });
    } catch (err) {
      if (err instanceof ApiError && err.status === 400) {
        failField("amount", "expense-amount", err.detail || "Valor inválido para este lançamento");
      } else if (err instanceof ApiError) {
        setError(err.detail || `Não foi possível registrar o ${kind === "EXPENSE" ? "gasto" : "aporte"}`);
      } else {
        setError("Erro inesperado. Revise os dados e tente registrar de novo.");
      }
    } finally { setBusy(false); }
  }

  if (awaitingApproval) {
    return (
      <div className={styles.form}>
        <Notice tone="info">Gasto enviado para aprovação do responsável pela verba. Ele só entra no saldo depois de aprovado.</Notice>
        <Button type="button" onClick={onCancel}>Fechar</Button>
      </div>
    );
  }

  return (
    <form onSubmit={submit} className={styles.form}>
      {error && <Notice tone="danger">{error}</Notice>}
      <p className={styles.context}>Verba: <strong>{envelope.name}</strong></p>
      <Field id="expense-amount" label={amountLabel(currency)} hint="Use vírgula para centavos (ex.: 120,00)." error={fieldErrors.amount}>
        <input
          inputMode="decimal"
          value={amountMask}
          onChange={e => setAmountMask(formatBRLInputMask(e.target.value))}
          placeholder="0,00"
          required
        />
      </Field>
      {kind === "EXPENSE" && (
        <div aria-live="polite" className={overdrawn ? styles.balancePreviewNegative : styles.balancePreview}>
          {balanceAfter && <BalancePreview envelope={envelope} balanceAfter={balanceAfter} />}
        </div>
      )}
      <Field id="expense-date" label="Data">
        <input type="date" value={occurredAt} onChange={e => setOccurredAt(e.target.value)} required max={todaySaoPaulo()} />
      </Field>
      <Field id="expense-desc" label="Descrição (opcional)" error={fieldErrors.description}>
        <input
          value={description}
          onChange={e => setDescription(e.target.value)}
          maxLength={140}
          placeholder={kind === "EXPENSE" ? "Ex: Posto Avenida" : "Ex: Reserva de setembro"}
        />
      </Field>
      <div className={styles.actions}>
        <Button variant="secondary" onClick={onCancel} disabled={busy}>Cancelar</Button>
        <Button type="submit" busy={busy}>
          {busy ? "Registrando…" : kind === "EXPENSE" ? "Registrar gasto" : "Registrar aporte"}
        </Button>
      </div>
    </form>
  );
}
