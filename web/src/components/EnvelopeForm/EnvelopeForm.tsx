"use client";

import { useState } from "react";
import { useAuth } from "../../auth/auth-context";
import { createApiClient, ApiError, type EnvelopeContext } from "../../lib/api";
import { useBusinessProfile } from "../../hooks/useBusinessProfile";
import { formatBRL, formatBRLInputMask, maskToPlain, subtractBRL } from "../../lib/money";
import { currentMonthSaoPaulo } from "../../lib/dates";
import { focusField } from "../../lib/form-errors";
import { Button } from "../ui/Button";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import styles from "./EnvelopeForm.module.css";

export type EnvelopePurpose = "LIMIT" | "GOAL" | "FIXED" | "SAVINGS_TARGET" | "ANNUAL_EXPENSE";

const PURPOSE_OPTIONS: { value: EnvelopePurpose; label: string; summary: string }[] = [
  { value: "LIMIT", label: "Limite de gasto", summary: "Teto mensal de consumo (ex.: mercado, lazer). O saldo reinicia no mês seguinte." },
  { value: "GOAL", label: "Meta de aporte", summary: "Valor planejado para aportar todo mês (ex.: investimentos). O saldo acumula." },
  { value: "FIXED", label: "Compromisso fixo", summary: "Conta mensal previsível (ex.: aluguel, internet). O saldo reinicia no mês seguinte." },
  { value: "SAVINGS_TARGET", label: "Meta de acumulação", summary: "Reserva para um objetivo com valor total definido. Não consome alocação mensal fixa." },
  { value: "ANNUAL_EXPENSE", label: "Gasto anual", summary: "Despesa que vence uma vez por ano (ex.: IPVA, seguro). Pode reservar parcela mensal." },
];

const MONTHS_PT = [
  "Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho",
  "Julho", "Agosto", "Setembro", "Outubro", "Novembro", "Dezembro",
];

type Props = {
  onSuccess(): void;
  onCancel(): void;
  initialPurpose?: EnvelopePurpose;
  allowedPurposes?: EnvelopePurpose[];
  unallocatedAmount?: string;
  onOpenGlossary?(): void;
};

export function EnvelopeForm({
  onSuccess,
  onCancel,
  initialPurpose = "LIMIT",
  allowedPurposes,
  unallocatedAmount,
  onOpenGlossary,
}: Props) {
  const { client } = useAuth();
  const api = createApiClient(client);
  const { profile } = useBusinessProfile();
  const [context, setContext] = useState<EnvelopeContext>("PERSONAL");
  const options = allowedPurposes
    ? PURPOSE_OPTIONS.filter((option) => allowedPurposes.includes(option.value))
    : PURPOSE_OPTIONS;
  const startingPurpose = options.some((option) => option.value === initialPurpose)
    ? initialPurpose
    : (options[0]?.value ?? "LIMIT");
  const [name, setName] = useState("");
  const [purpose, setPurpose] = useState<EnvelopePurpose>(startingPurpose);
  const [amountMask, setAmountMask] = useState("");
  const [targetMask, setTargetMask] = useState("");
  const [targetMonth, setTargetMonth] = useState("");
  const [dueMonth, setDueMonth] = useState("1");
  const [dueDay, setDueDay] = useState("10");
  const [fundingMode, setFundingMode] = useState<"MONTHLY" | "ONE_TIME">("MONTHLY");
  const [wealthAllocation, setWealthAllocation] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<"name" | "amount" | "target" | "due", string>>>({});

  /** Erro de um campo: mensagem junto do controle, foco nele, sem Notice no topo. */
  function failField(field: "name" | "amount" | "target" | "due", id: string, message: string) {
    setFieldErrors({ [field]: message });
    focusField(id);
  }

  const amountFieldId = purpose === "SAVINGS_TARGET"
    ? "envelope-target"
    : purpose === "ANNUAL_EXPENSE" ? "envelope-annual-amount" : "envelope-amount";

  const selectedOption = options.find((o) => o.value === purpose);
  const usesBaseAllocation = purpose !== "SAVINGS_TARGET" && purpose !== "ANNUAL_EXPENSE";
  const outsideBudget = context === "BUSINESS" && profile?.budgetMode === "SEPARATE";
  const remainingAfter =
    usesBaseAllocation && unallocatedAmount && !outsideBudget
      ? subtractBRL(unallocatedAmount, maskToPlain(amountMask) || "0.00")
      : null;
  const exceedsUnallocated = remainingAfter?.startsWith("-") ?? false;

  async function submit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setFieldErrors({});
    const plain = purpose === "SAVINGS_TARGET" || purpose === "ANNUAL_EXPENSE" ? "0.00" : maskToPlain(amountMask);
    const targetPlain = maskToPlain(targetMask);
    if (!plain) { failField("amount", "envelope-amount", "Informe o valor em BRL"); return; }
    if (!/^\d{1,17}\.\d{2}$/.test(plain)) { failField("amount", "envelope-amount", "Valor deve ter duas casas decimais, ex: 400,00"); return; }
    if (purpose === "SAVINGS_TARGET" && (!targetPlain || !/^\d{1,17}\.\d{2}$/.test(targetPlain) || targetPlain === "0.00")) {
      failField("target", "envelope-target", "Informe um alvo maior que zero, ex: 1.000,00"); return;
    }
    if (purpose === "ANNUAL_EXPENSE") {
      if (!targetPlain || !/^\d{1,17}\.\d{2}$/.test(targetPlain) || targetPlain === "0.00") {
        failField("target", "envelope-annual-amount", "Informe o valor anual, ex: 1.000,00"); return;
      }
      if (Number(dueMonth) < 1 || Number(dueMonth) > 12) { failField("due", "envelope-due-month", "Mês do vencimento entre 1 e 12"); return; }
      if (Number(dueDay) < 1 || Number(dueDay) > 31) { failField("due", "envelope-due-day", "Dia do vencimento entre 1 e 31"); return; }
    }
    if (name.trim().length === 0 || name.trim().length > 80) { failField("name", "envelope-name", "Nome deve ter entre 1 e 80 caracteres"); return; }
    setBusy(true);
    try {
      await api.createEnvelope({ name: name.trim(), purpose, baseAmount: { amount: plain, currency: "BRL" },
        wealthAllocation,
        ...(profile ? { context } : {}),
        ...(purpose === "SAVINGS_TARGET" ? { targetAmount: { amount: targetPlain, currency: "BRL" } } : {}),
        ...(purpose === "SAVINGS_TARGET" && targetMonth ? { targetMonth } : {}),
        ...(purpose === "ANNUAL_EXPENSE" ? { annualAmount: { amount: targetPlain, currency: "BRL" }, dueMonth: Number(dueMonth), dueDay: Number(dueDay), fundingMode } : {}) });
      onSuccess();
    } catch (err) {
      if (err instanceof ApiError) {
        if (err.code === "allocation.exceeds_income") {
          const excess = err.excess ? formatBRL(err.excess) : "";
          failField("amount", amountFieldId, excess
            ? `Soma das verbas excede a renda (excesso ${excess})`
            : (err.detail || "Soma das verbas excede a renda"));
        } else setError(err.detail || "Não foi possível criar a verba");
      } else setError("Erro inesperado. Revise os dados e tente criar a verba de novo.");
    } finally { setBusy(false); }
  }

  return (
    <form onSubmit={submit} className={styles.form}>
      {error && <Notice tone="danger">{error}</Notice>}
      <Field id="envelope-name" label="Nome da verba" error={fieldErrors.name}>
        <input value={name} onChange={e => setName(e.target.value)} maxLength={80} required placeholder="Ex: Combustível" />
      </Field>
      <Field
        id="envelope-purpose"
        label="Natureza"
        hint={selectedOption?.summary}
      >
        <select value={purpose} onChange={e => setPurpose(e.target.value as EnvelopePurpose)}>
          {options.map((option) => (
            <option key={option.value} value={option.value}>{option.label}</option>
          ))}
        </select>
      </Field>
      {profile && (
        <Field id="envelope-context" label="Contexto">
          <select value={context} onChange={e => setContext(e.target.value as EnvelopeContext)}>
            <option value="PERSONAL">Pessoal</option>
            <option value="BUSINESS">Negócio</option>
          </select>
        </Field>
      )}
      {onOpenGlossary && (
        <p className={styles.glossaryHint}>
          Em dúvida sobre o tipo?{" "}
          <Button type="button" variant="text" onClick={onOpenGlossary}>Ver glossário</Button>
        </p>
      )}
      {purpose === "SAVINGS_TARGET" ? (
        <>
        <Field
          id="envelope-target"
          label="Valor total da meta (BRL)"
          hint="Aporte qualquer valor até chegar ao alvo. Esta verba não recebe alocação mensal."
          error={fieldErrors.target ?? fieldErrors.amount}
        >
          <input
            inputMode="decimal"
            value={targetMask}
            onChange={e => setTargetMask(formatBRLInputMask(e.target.value))}
            placeholder="1.000,00"
            required
          />
        </Field>
        <Field id="envelope-target-month" label="Prazo (opcional)" hint="Mês e ano (AAAA-MM) em que pretende alcançar o alvo.">
          <input type="month" min={currentMonthSaoPaulo()} value={targetMonth} onChange={e => setTargetMonth(e.target.value)} />
        </Field>
        </>
      ) : purpose === "ANNUAL_EXPENSE" ? (
        <>
          <Field id="envelope-annual-amount" label="Valor anual (BRL)" error={fieldErrors.target ?? fieldErrors.amount}>
            <input
              inputMode="decimal"
              value={targetMask}
              onChange={e => setTargetMask(formatBRLInputMask(e.target.value))}
              placeholder="1.000,00"
              required
            />
          </Field>
          <Field id="envelope-due-month" label="Mês do vencimento" error={fieldErrors.due}>
            <select value={dueMonth} onChange={e => setDueMonth(e.target.value)} required>
              {MONTHS_PT.map((label, idx) => (
                <option key={label} value={String(idx + 1)}>{label}</option>
              ))}
            </select>
          </Field>
          <Field id="envelope-due-day" label="Dia do vencimento" error={fieldErrors.due}>
            <input type="number" min="1" max="31" value={dueDay} onChange={e => setDueDay(e.target.value)} required />
          </Field>
          <Field id="envelope-funding-mode" label="Como reservar" hint="O gasto é sempre registrado manualmente. No modo mensal, o saldo reservado não reinicia.">
            <select value={fundingMode} onChange={e => setFundingMode(e.target.value as "MONTHLY" | "ONE_TIME")}>
              <option value="MONTHLY">Uma parcela por mês até o vencimento</option>
              <option value="ONE_TIME">Pagar somente no vencimento</option>
            </select>
          </Field>
        </>
      ) : (
        <>
          <Field id="envelope-amount" label="Valor-base (BRL)" hint="Use vírgula para centavos (ex.: 400,00)." error={fieldErrors.amount}>
            <input
              inputMode="decimal"
              value={amountMask}
              onChange={e => setAmountMask(formatBRLInputMask(e.target.value))}
              placeholder="0,00"
              required
            />
          </Field>
          {unallocatedAmount && !outsideBudget && (
            <div
              aria-live="polite"
              className={exceedsUnallocated ? styles.balancePreviewNegative : styles.balancePreview}
            >
              <p>
                Não alocado disponível: <strong>{formatBRL(unallocatedAmount)}</strong>
                {remainingAfter ? ` · após criar: ${formatBRL(remainingAfter)}` : ""}
              </p>
              {exceedsUnallocated && (
                <p>Este valor ultrapassa o saldo não alocado da sua renda mensal.</p>
              )}
            </div>
          )}
        </>
      )}
      <label className={styles.checkbox}>
        <input
          type="checkbox"
          checked={wealthAllocation}
          onChange={(event) => setWealthAllocation(event.target.checked)}
        />{" "}
        Alocação de patrimônio
        <span className={styles.glossaryHint}>
          Saídas desta verba contam como “apliquei”, não como consumo.
        </span>
      </label>
      <div className={styles.actions}>
        <Button variant="secondary" onClick={onCancel} disabled={busy}>Cancelar</Button>
        <Button type="submit" busy={busy}>{busy ? "Salvando…" : "Criar verba"}</Button>
      </div>
    </form>
  );
}
