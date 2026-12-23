import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Field } from "../components/Field";
import { MonthSelector } from "../components/MonthSelector";
import dialogStyles from "../components/ExpenseDialog.module.css";
import {
  acceptSuggestion,
  ApiError,
  dismissSuggestion,
  getBillCalendar,
  getSubscriptions,
  getSubscriptionSuggestions,
} from "../lib/api";
import { formatDateLabel } from "../lib/dates";
import { IpcError } from "../lib/ipc";
import { formatBRL, maskPtBR, toPlainAmount } from "../lib/money";
import type { Bill, SubscriptionList, SubscriptionSuggestion } from "../lib/types";
import styles from "./Screens.module.css";

const STATUS_LABELS: Record<Bill["status"], string> = {
  PAID: "Paga",
  PENDING: "Pendente",
  SKIPPED: "Pulada",
  SCHEDULED: "Prevista",
};

type Props = {
  month: string;
  onMonthChange: (month: string) => void;
  revision: number;
  onAuthRequired: () => void;
};

export function SubscriptionsScreen({ month, onMonthChange, revision, onAuthRequired }: Props) {
  const [data, setData] = useState<{ list: SubscriptionList; suggestions: SubscriptionSuggestion[] } | null>(null);
  const [calendar, setCalendar] = useState<{ month: string; items: Bill[] } | null>(null);
  const [failure, setFailure] = useState<Error | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [accepting, setAccepting] = useState<SubscriptionSuggestion | null>(null);
  const [localRevision, setLocalRevision] = useState(0);

  const reload = useCallback(() => {
    setFailure(null);
    setLocalRevision((n) => n + 1);
  }, []);
  const fail = useCallback(
    (error: Error) => {
      if (error instanceof IpcError && error.authRequired) onAuthRequired();
      else setFailure(error);
    },
    [onAuthRequired],
  );

  useEffect(() => {
    let active = true;
    Promise.all([getSubscriptions(), getSubscriptionSuggestions()])
      .then(([list, suggestions]) => active && setData({ list, suggestions: suggestions.items }))
      .catch((error: Error) => active && fail(error));
    return () => {
      active = false;
    };
  }, [revision, localRevision, fail]);

  useEffect(() => {
    let active = true;
    getBillCalendar(month)
      .then((loaded) => active && setCalendar(loaded))
      .catch((error: Error) => active && fail(error));
    return () => {
      active = false;
    };
  }, [month, revision, localRevision, fail]);

  async function dismiss(suggestion: SubscriptionSuggestion) {
    setActionError(null);
    try {
      await dismissSuggestion(suggestion.envelopeId, suggestion.description);
      reload();
    } catch (error) {
      setActionError((error as Error).message);
    }
  }

  const bills = calendar?.month === month ? calendar.items : null;

  return (
    <div className={styles.screen}>
      <header className={styles.header}>
        <h1 className={styles.title}>Assinaturas</h1>
      </header>

      {failure instanceof ApiError && failure.code === "PREMIUM_REQUIRED" ? (
        <p className={styles.empty}>Assinaturas é um recurso premium e não está disponível para a sua conta.</p>
      ) : failure ? (
        <div role="alert">
          <p className={styles.error}>{failure.message}</p>
          <button className={styles.rowAction} type="button" onClick={reload}>
            Tentar novamente
          </button>
        </div>
      ) : data === null ? (
        <p role="status">Carregando as assinaturas…</p>
      ) : (
        <>
          {actionError ? (
            <p className={styles.error} role="alert">
              {actionError}
            </p>
          ) : null}
          <div className={styles.card}>
            <span className={styles.cardLabel}>Total mensal</span>
            <span className={styles.cardValue}>{formatBRL(data.list.monthlyTotal.amount)}</span>
          </div>

          <section aria-labelledby="assinaturas-lista">
            <h2 className={styles.sectionTitle} id="assinaturas-lista">
              Suas assinaturas
            </h2>
            {data.list.items.length === 0 ? (
              <p className={styles.empty}>
                Nenhuma assinatura ainda. Para ela aparecer aqui, cadastre uma recorrência de despesa em uma verba.
              </p>
            ) : (
              <ul className={styles.list}>
                {data.list.items.map((item) => (
                  <li className={styles.row} key={item.id}>
                    <div className={styles.rowMain}>
                      <span className={styles.rowName}>{item.description ?? item.envelopeName}</span>
                      <span className={styles.rowPurpose}>
                        {item.envelopeName} · dia {item.dayOfMonth}
                        {item.active && item.nextDueDate ? ` · próxima em ${formatDateLabel(item.nextDueDate)}` : ""}
                        {item.active ? "" : " · Pausada"}
                      </span>
                      {item.priceIncrease ? (
                        <span className={styles.rowPurpose}>
                          Reajuste: de {formatBRL(item.priceIncrease.previousAmount.amount)} para{" "}
                          {formatBRL(item.priceIncrease.newAmount.amount)}
                        </span>
                      ) : null}
                    </div>
                    <span className={styles.rowAmount}>{formatBRL(item.amount.amount)}</span>
                  </li>
                ))}
              </ul>
            )}
          </section>

          {data.suggestions.length > 0 ? (
            <section aria-labelledby="assinaturas-sugestoes">
              <h2 className={styles.sectionTitle} id="assinaturas-sugestoes">
                Sugestões
              </h2>
              <ul className={styles.list}>
                {data.suggestions.map((suggestion) => (
                  <li className={styles.row} key={`${suggestion.envelopeId}:${suggestion.description}`}>
                    <div className={styles.rowMain}>
                      <span className={styles.rowName}>{suggestion.description}</span>
                      <span className={styles.rowPurpose}>
                        {suggestion.envelopeName} · dia {suggestion.dayOfMonth} ·{" "}
                        {formatBRL(suggestion.amount.amount)}
                      </span>
                    </div>
                    <button
                      className={styles.rowAction}
                      type="button"
                      aria-label={`Aceitar ${suggestion.description}`}
                      onClick={() => setAccepting(suggestion)}
                    >
                      Aceitar
                    </button>
                    <button
                      className={styles.rowAction}
                      type="button"
                      aria-label={`Ignorar ${suggestion.description}`}
                      onClick={() => void dismiss(suggestion)}
                    >
                      Ignorar
                    </button>
                  </li>
                ))}
              </ul>
            </section>
          ) : null}

          <section aria-labelledby="assinaturas-contas">
            <div className={styles.header}>
              <h2 className={styles.sectionTitle} id="assinaturas-contas">
                Contas do mês
              </h2>
              <MonthSelector month={month} onChange={onMonthChange} />
            </div>
            {bills === null ? (
              <p className={styles.cardNote}>Buscando as contas…</p>
            ) : bills.length === 0 ? (
              <p className={styles.empty}>Nenhuma conta neste mês.</p>
            ) : (
              <ul className={styles.list}>
                {bills.map((bill, index) => (
                  <li className={styles.row} key={`${bill.date}:${bill.envelopeId}:${index}`}>
                    <div className={styles.rowMain}>
                      <span className={styles.rowName}>{bill.title}</span>
                      <span className={styles.rowPurpose}>
                        {formatDateLabel(bill.date)} · {bill.envelopeName} · {STATUS_LABELS[bill.status]}
                      </span>
                    </div>
                    <span className={styles.rowAmount}>{formatBRL(bill.amount.amount)}</span>
                  </li>
                ))}
              </ul>
            )}
          </section>
        </>
      )}

      {accepting ? (
        <AcceptDialog
          suggestion={accepting}
          onClose={() => setAccepting(null)}
          onAccepted={() => {
            setAccepting(null);
            reload();
          }}
        />
      ) : null}
    </div>
  );
}

function AcceptDialog({
  suggestion,
  onClose,
  onAccepted,
}: {
  suggestion: SubscriptionSuggestion;
  onClose: () => void;
  onAccepted: () => void;
}) {
  const [amount, setAmount] = useState(() => maskPtBR(suggestion.amount.amount));
  const [day, setDay] = useState(String(suggestion.dayOfMonth));
  const [error, setError] = useState<string | null>(null);
  const [pending, setPending] = useState(false);

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        event.preventDefault();
        onClose();
      }
    }
    document.addEventListener("keydown", onKeyDown);
    return () => document.removeEventListener("keydown", onKeyDown);
  }, [onClose]);

  async function submit(event: FormEvent) {
    event.preventDefault();
    const plain = toPlainAmount(amount);
    const dayOfMonth = Number(day);
    if (plain === null || !Number.isInteger(dayOfMonth) || dayOfMonth < 1 || dayOfMonth > 31) {
      setError("Informe um valor positivo e um dia de 1 a 31.");
      return;
    }
    setPending(true);
    try {
      await acceptSuggestion({
        envelopeId: suggestion.envelopeId,
        description: suggestion.description,
        amount: { amount: plain, currency: "BRL" },
        dayOfMonth,
      });
      onAccepted();
    } catch (failure) {
      setError((failure as Error).message);
      setPending(false);
    }
  }

  return (
    <div className={dialogStyles.backdrop}>
      <div className={dialogStyles.dialog} role="dialog" aria-modal="true" aria-labelledby="titulo-aceite">
        <h2 className={dialogStyles.title} id="titulo-aceite">
          Aceitar {suggestion.description}
        </h2>
        <p className={dialogStyles.envelope}>Vira uma recorrência da verba {suggestion.envelopeName}.</p>
        <form className={dialogStyles.form} onSubmit={submit}>
          {error ? (
            <p className={styles.error} role="alert">
              {error}
            </p>
          ) : null}
          <Field
            id="aceite-valor"
            label="Valor (R$)"
            inputMode="decimal"
            value={amount}
            onChange={(value) => setAmount(maskPtBR(value))}
            autoFocus
          />
          <Field id="aceite-dia" label="Dia do mês" type="number" value={day} onChange={setDay} />
          <div className={dialogStyles.actions}>
            <button className={dialogStyles.ghost} type="button" onClick={onClose}>
              Cancelar
            </button>
            <button className={dialogStyles.primary} type="submit" disabled={pending}>
              Confirmar
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
