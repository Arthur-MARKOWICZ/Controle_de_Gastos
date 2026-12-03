import { useCallback, useEffect, useState } from "react";
import { createExtraIncome, deleteExtraIncome, listExtraIncome } from "../lib/api";
import { todaySaoPaulo } from "../lib/dates";
import { IpcError } from "../lib/ipc";
import { formatBRL, maskPtBR, toPlainAmount } from "../lib/money";
import type { ExtraIncomeList } from "../lib/types";
import styles from "./Recurring.module.css";

type Props = {
  month: string;
  /** Recarrega o resumo do mês depois de registrar ou remover. */
  onChanged: () => void;
  onAuthRequired: () => void;
};

/** Rendas extras avulsas do mês; valem só na competência (ADR-0038). */
export function ExtraIncomePanel({ month, onChanged, onAuthRequired }: Props) {
  const [data, setData] = useState<ExtraIncomeList | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [description, setDescription] = useState("");
  const [masked, setMasked] = useState("");
  const [date, setDate] = useState(() => {
    const today = todaySaoPaulo();
    return today.startsWith(month) ? today : `${month}-01`;
  });
  const [busy, setBusy] = useState(false);
  const [pendingDelete, setPendingDelete] = useState<string | null>(null);
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let active = true;
    listExtraIncome(month)
      .then((reply) => { if (active) setData(reply); })
      .catch((failure: unknown) => {
        if (!active) return;
        if (failure instanceof IpcError && failure.authRequired) { onAuthRequired(); return; }
        setError("Não foi possível carregar as rendas extras.");
      });
    return () => { active = false; };
  }, [month, reload, onAuthRequired]);

  const run = useCallback(async (action: () => Promise<void>, fallback: string) => {
    setBusy(true);
    setError(null);
    try {
      await action();
      setReload((n) => n + 1);
      onChanged();
    } catch (failure) {
      if (failure instanceof IpcError && failure.authRequired) { onAuthRequired(); return; }
      setError(failure instanceof Error && failure.message ? failure.message : fallback);
    } finally {
      setBusy(false);
    }
  }, [onChanged, onAuthRequired]);

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    const plain = toPlainAmount(masked);
    if (!plain) { setError("Informe um valor em reais com duas casas decimais, maior que zero."); return; }
    if (!description.trim()) { setError("Informe uma descrição."); return; }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) { setError("Informe a data."); return; }
    await run(async () => {
      await createExtraIncome({ amount: plain, description: description.trim(), date });
      setDescription("");
      setMasked("");
    }, "Não foi possível registrar a renda extra. Tente novamente.");
  }

  return (
    <section className={styles.block} aria-label="Rendas extras do mês">
      <h2 className={styles.title}>Rendas extras</h2>
      <p className={styles.meta}>Somam ao não alocado só deste mês; a renda fixa não muda.</p>
      {error ? <p className={styles.error} role="alert">{error}</p> : null}
      {data === null && !error ? <p role="status" className={styles.meta}>Carregando…</p> : null}
      {data?.entries.length === 0 ? (
        <p className={styles.meta}>Nenhuma renda extra neste mês. Use o formulário abaixo para registrar a primeira.</p>
      ) : null}
      {data && data.entries.length > 0 ? (
        <>
          <ul className={styles.list}>
            {data.entries.map((entry) => (
              <li className={styles.item} key={entry.id}>
                <div className={styles.text}>
                  <span className={styles.name}>{entry.description}</span>
                  <span className={styles.meta}>{formatBRL(entry.amount)} · {entry.date.split("-").reverse().join("/")}</span>
                </div>
                {pendingDelete === entry.id ? (
                  <div className={styles.actions}>
                    <button className={styles.secondary} type="button" disabled={busy}
                      aria-label={`Confirmar remoção de ${entry.description}`}
                      onClick={() => void run(async () => { await deleteExtraIncome(entry.id); setPendingDelete(null); }, "Não foi possível remover a renda extra. Tente novamente.")}>
                      Remover de vez
                    </button>
                    <button className={styles.secondary} type="button" disabled={busy} onClick={() => setPendingDelete(null)}>
                      Manter
                    </button>
                  </div>
                ) : (
                  <div className={styles.actions}>
                    <button className={styles.secondary} type="button" disabled={busy}
                      aria-label={`Remover ${entry.description}`} onClick={() => setPendingDelete(entry.id)}>
                      Remover
                    </button>
                  </div>
                )}
              </li>
            ))}
          </ul>
          <p className={styles.meta}>Total do mês: {formatBRL(data.total)}</p>
        </>
      ) : null}
      <form className={styles.adjust} onSubmit={(event) => void submit(event)} noValidate>
        <label className={styles.field} htmlFor="extra-desc">
          Descrição
          <input id="extra-desc" maxLength={120} value={description} onChange={(e) => setDescription(e.target.value)} />
        </label>
        <label className={styles.field} htmlFor="extra-valor">
          Valor
          <input id="extra-valor" inputMode="decimal" value={masked} onChange={(e) => setMasked(maskPtBR(e.target.value))} />
        </label>
        <label className={styles.field} htmlFor="extra-data">
          Data
          <input id="extra-data" type="date" value={date} onChange={(e) => setDate(e.target.value)} />
        </label>
        <button className={styles.primary} type="submit" disabled={busy}>Registrar renda extra</button>
      </form>
    </section>
  );
}
