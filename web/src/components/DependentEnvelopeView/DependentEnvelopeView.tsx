"use client";

import { FormEvent, useCallback, useEffect, useState } from "react";
import { ApiError, type ApiClient, type CurrencyCode, type LedgerEntryDTO, type PendingExpenseDTO } from "../../lib/api";
import { todaySaoPaulo } from "../../lib/dates";
import { amountLabel, formatMoney, formatBRLInputMask, maskToPlain } from "../../lib/money";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import styles from "../SharedEnvelopeManagement/SharedEnvelopeManagement.module.css";

type Props = { client: ApiClient; envelopeId: string; envelopeName: string; currency?: CurrencyCode };

/** Visão do dependente: só os próprios lançamentos e pendências, e o registro de gasto (ADR-0041). */
export function DependentEnvelopeView({ client, envelopeId, envelopeName, currency = "BRL" }: Props) {
  const [entries, setEntries] = useState<LedgerEntryDTO[]>([]);
  const [pending, setPending] = useState<PendingExpenseDTO[]>([]);
  const [amount, setAmount] = useState("");
  const [description, setDescription] = useState("");
  const [message, setMessage] = useState<{ tone: "success" | "danger"; text: string } | null>(null);
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    const [page, approvals] = await Promise.all([client.getEntries(envelopeId), client.listApprovals(envelopeId)]);
    setEntries(page.items);
    setPending(approvals.items.filter((item) => item.status === "PENDING"));
  }, [client, envelopeId]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void load().catch(() => setMessage({ tone: "danger", text: "Não foi possível carregar seus lançamentos." }));
    }, 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    const plain = maskToPlain(amount);
    if (!/^\d{1,17}\.\d{2}$/.test(plain) || plain === "0.00") {
      setMessage({ tone: "danger", text: "Informe um valor positivo, como 25,00." });
      return;
    }
    setBusy(true);
    setMessage(null);
    try {
      const result = await client.createEntry(envelopeId, {
        kind: "EXPENSE",
        amount: { amount: plain, currency },
        occurredAt: todaySaoPaulo(),
        description: description.trim() || null,
      });
      const waiting = "status" in result && result.status === "PENDING";
      setMessage({ tone: "success", text: waiting ? "Gasto enviado para aprovação do responsável." : "Gasto registrado." });
      setAmount("");
      setDescription("");
      await load();
    } catch (failure) {
      setMessage({ tone: "danger", text: failure instanceof ApiError ? failure.detail : "Não foi possível registrar o gasto." });
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className={styles.panel}>
      <h3 className={styles.heading}>{envelopeName}</h3>
      {message && <Notice tone={message.tone}>{message.text}</Notice>}
      <form className={styles.fields} onSubmit={(event) => void submit(event)}>
        <label>
          {amountLabel(currency)}
          <input inputMode="decimal" value={amount} placeholder="0,00"
            onChange={(event) => setAmount(formatBRLInputMask(event.target.value))} />
        </label>
        <label>
          Descrição (opcional)
          <input value={description} maxLength={140} onChange={(event) => setDescription(event.target.value)} />
        </label>
        <div className={styles.actions}>
          <Button type="submit" disabled={busy}>Registrar gasto</Button>
        </div>
      </form>
      {pending.length > 0 && (
        <>
          <h4 className={styles.heading}>Aguardando aprovação</h4>
          <ul className={styles.list}>
            {pending.map((item) => (
              <li key={item.id} className={styles.row}>
                <span>{item.description ?? "Gasto"}</span>
                <span>{formatMoney(item.amount.amount, item.amount.currency)}</span>
              </li>
            ))}
          </ul>
        </>
      )}
      <h4 className={styles.heading}>Meus lançamentos</h4>
      <ul className={styles.list}>
        {entries.map((entry) => (
          <li key={entry.id} className={styles.row}>
            <span>{entry.description ?? "Gasto"}</span>
            <span>{formatMoney(entry.amount.amount, entry.amount.currency)}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}
