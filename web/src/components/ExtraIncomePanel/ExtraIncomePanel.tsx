"use client";

import { FormEvent, useCallback, useEffect, useState } from "react";
import type { ApiClient, ExtraIncomeListDTO } from "../../lib/api";
import { formatDateLabel, todaySaoPaulo } from "../../lib/dates";
import { formatBRL, formatBRLInputMask, maskToPlain } from "../../lib/money";
import { Button } from "../ui/Button";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import styles from "../RecurringEntriesPanel/RecurringEntriesPanel.module.css";

type Props = {
  client: ApiClient;
  month: string;
  /** Chamado após registrar ou remover, para recarregar o resumo do mês. */
  onChanged(): void;
  onClose(): void;
};

/** Rendas extras avulsas do mês (13º, PLR, freela); valem só na competência (ADR-0038). */
export function ExtraIncomePanel({ client, month, onChanged, onClose }: Props) {
  const [data, setData] = useState<ExtraIncomeListDTO | null>(null);
  const [amountMask, setAmountMask] = useState("");
  const [description, setDescription] = useState("");
  const [date, setDate] = useState(() => {
    const today = todaySaoPaulo();
    return today.startsWith(month) ? today : `${month}-01`;
  });
  const [error, setError] = useState<string | null>(null);
  const [fieldError, setFieldError] = useState<{ amount?: string; description?: string; date?: string }>({});
  const [busy, setBusy] = useState(false);
  const [pendingDelete, setPendingDelete] = useState<string | null>(null);

  const load = useCallback(() => {
    setError(null);
    void client.listExtraIncome(month)
      .then(setData)
      .catch(() => setError("Não foi possível carregar as rendas extras."));
  }, [client, month]);

  useEffect(() => {
    const timer = window.setTimeout(() => load(), 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    const plain = maskToPlain(amountMask);
    const errors: typeof fieldError = {};
    if (!/^\d{1,17}\.\d{2}$/.test(plain) || plain === "0.00") errors.amount = "Informe um valor positivo";
    if (!description.trim()) errors.description = "Informe uma descrição";
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) errors.date = "Informe a data";
    setFieldError(errors);
    if (errors.amount || errors.description || errors.date) return;
    setBusy(true);
    setError(null);
    try {
      await client.createExtraIncome({ amount: plain, description: description.trim(), date });
      setAmountMask("");
      setDescription("");
      load();
      onChanged();
    } catch (failure) {
      setError(failure instanceof Error && failure.message ? failure.message : "Não foi possível registrar a renda extra. Tente novamente.");
    } finally {
      setBusy(false);
    }
  }

  async function remove(id: string) {
    setBusy(true);
    setError(null);
    try {
      await client.deleteExtraIncome(id);
      setPendingDelete(null);
      load();
      onChanged();
    } catch {
      setError("Não foi possível remover a renda extra. Tente novamente.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className={styles.panel}>
      <p className={styles.lead}>
        Rendas avulsas somam ao dinheiro não alocado só deste mês. A renda fixa e o limite das verbas-base não mudam.
      </p>

      {error && <Notice tone="danger">{error}</Notice>}

      <ul className={styles.list} aria-label="Rendas extras do mês">
        {data === null && !error && <li className={styles.empty}>Carregando…</li>}
        {data?.entries.length === 0 && (
          <li className={styles.empty}>Nenhuma renda extra neste mês. Use o formulário abaixo para registrar a primeira.</li>
        )}
        {data?.entries.map((entry) => (
          <li key={entry.id} className={styles.item}>
            <div className={styles.itemText}>
              <strong>{entry.description}</strong>
              <span>{formatBRL(entry.amount)} · {formatDateLabel(entry.date)}</span>
            </div>
            <div className={styles.itemActions}>
              {pendingDelete === entry.id ? (
                <>
                  <Button variant="secondary" disabled={busy} onClick={() => setPendingDelete(null)}>Manter</Button>
                  <Button disabled={busy} aria-label={`Confirmar remoção de ${entry.description}`} onClick={() => void remove(entry.id)}>
                    Remover de vez
                  </Button>
                </>
              ) : (
                <Button variant="text" disabled={busy} aria-label={`Remover ${entry.description}`} onClick={() => setPendingDelete(entry.id)}>
                  Remover
                </Button>
              )}
            </div>
          </li>
        ))}
      </ul>
      {data && data.entries.length > 0 && <p className={styles.lead}>Total do mês: <strong>{formatBRL(data.total)}</strong></p>}

      <form className={styles.form} onSubmit={(event) => void submit(event)} noValidate>
        <h3 className={styles.formTitle}>Nova renda extra</h3>
        <Field id="extra-description" label="Descrição" error={fieldError.description}>
          <input value={description} maxLength={120} placeholder="Ex.: 13º salário"
            onChange={(event) => setDescription(event.target.value)} />
        </Field>
        <Field id="extra-amount" label="Valor (BRL)" error={fieldError.amount}>
          <input inputMode="decimal" placeholder="0,00" value={amountMask}
            onChange={(event) => setAmountMask(formatBRLInputMask(event.target.value))} />
        </Field>
        <Field id="extra-date" label="Data" error={fieldError.date}>
          <input type="date" value={date} onChange={(event) => setDate(event.target.value)} />
        </Field>
        <div className={styles.actions}>
          <Button type="submit" busy={busy}>Registrar renda extra</Button>
          <Button type="button" variant="secondary" onClick={onClose} disabled={busy}>Fechar</Button>
        </div>
      </form>
    </div>
  );
}
