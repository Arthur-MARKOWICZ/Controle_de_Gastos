"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useAuth } from "../../auth/auth-context";
import {
  ApiError,
  createApiClient,
  type BillDTO,
  type SubscriptionListDTO,
  type SubscriptionSuggestionDTO,
} from "../../lib/api";
import { currentMonthSaoPaulo, formatDateLabel, formatMonthLabel } from "../../lib/dates";
import { formatBRL, formatBRLInputMask, isValidBRL, maskToPlain } from "../../lib/money";
import { AppShell } from "../AppShell/AppShell";
import { Button } from "../ui/Button";
import { Dialog } from "../ui/Dialog";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import { PageHeader } from "../ui/PageHeader";
import base from "../VerbasPage/Verbas.module.css";
import styles from "./SubscriptionsPage.module.css";

const STATUS_LABELS: Record<BillDTO["status"], string> = {
  PAID: "Paga",
  PENDING: "Pendente",
  SKIPPED: "Pulada",
  SCHEDULED: "Prevista",
};

type Data = { list: SubscriptionListDTO; suggestions: SubscriptionSuggestionDTO[] };

function shiftMonth(month: string, delta: number): string {
  const [year, value] = month.split("-").map(Number);
  return new Date(Date.UTC(year, value - 1 + delta, 1)).toISOString().slice(0, 7);
}

export function SubscriptionsPage({ email, onLogout }: { email: string; onLogout(): void }) {
  const { client } = useAuth();
  const api = useMemo(() => createApiClient(client), [client]);
  const [data, setData] = useState<Data | null>(null);
  const [month, setMonth] = useState(currentMonthSaoPaulo);
  const [calendar, setCalendar] = useState<{ month: string; items: BillDTO[] } | null>(null);
  const [failure, setFailure] = useState<"premium" | "error" | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [accepting, setAccepting] = useState<SubscriptionSuggestionDTO | null>(null);
  const [version, setVersion] = useState(0);
  const reload = useCallback(() => {
    setFailure(null);
    setVersion((current) => current + 1);
  }, []);
  const fail = useCallback((error: unknown) => {
    setFailure(error instanceof ApiError && error.code === "PREMIUM_REQUIRED" ? "premium" : "error");
  }, []);

  useEffect(() => {
    void Promise.all([api.getSubscriptions(), api.getSubscriptionSuggestions()])
      .then(([list, suggestions]) => setData({ list, suggestions: suggestions.items }))
      .catch(fail);
  }, [api, fail, version]);

  useEffect(() => {
    let stale = false;
    void api
      .getBillCalendar(month)
      .then((loaded) => {
        if (!stale) setCalendar(loaded);
      })
      .catch(fail);
    return () => {
      stale = true;
    };
  }, [api, fail, month, version]);

  async function dismiss(suggestion: SubscriptionSuggestionDTO) {
    setActionError(null);
    try {
      await api.dismissSubscriptionSuggestion(suggestion.envelopeId, suggestion.description);
      reload();
    } catch {
      setActionError("Não foi possível ignorar a sugestão. Tente novamente.");
    }
  }

  const bills = calendar?.month === month ? calendar.items : null;

  return (
    <AppShell current="subscriptions" email={email} onLogout={onLogout}>
      <PageHeader
        eyebrow="Planejamento"
        title="Assinaturas"
        description="Quanto as assinaturas custam por mês e o que vence a seguir, nas suas verbas."
      />
      {failure === "premium" ? (
        <Notice tone="info">Assinaturas é um recurso premium e não está disponível para a sua conta.</Notice>
      ) : failure === "error" ? (
        <Notice tone="danger">
          Não foi possível carregar as assinaturas.{" "}
          <Button variant="text" onClick={reload}>
            Tentar novamente
          </Button>
        </Notice>
      ) : data === null ? (
        <p className={base.emptyState} role="status">
          Carregando assinaturas…
        </p>
      ) : (
        <>
          {actionError && <Notice tone="danger">{actionError}</Notice>}
          <p className={styles.total}>
            <span>Total mensal</span>
            <strong>{formatBRL(data.list.monthlyTotal.amount)}</strong>
          </p>

          <section className={base.purposeSection} aria-labelledby="subscriptions-list">
            <div className={base.sectionHeader}>
              <h2 id="subscriptions-list">Suas assinaturas</h2>
            </div>
            {data.list.items.length === 0 ? (
              <div className={base.emptyState} role="status">
                <p>Nenhuma assinatura ainda. Para ela aparecer aqui, cadastre uma recorrência de despesa em uma verba.</p>
                <Link className={styles.envelopesLink} href="/verbas">Ir para Verbas</Link>
              </div>
            ) : (
              <ul className={styles.list}>
                {data.list.items.map((item) => (
                  <li key={item.id} className={styles.row}>
                    <span className={styles.text}>
                      <strong>{item.description ?? item.envelopeName}</strong>
                      <span>
                        {item.envelopeName} · dia {item.dayOfMonth}
                        {item.active && item.nextDueDate && ` · próxima em ${formatDateLabel(item.nextDueDate)}`}
                        {!item.active && " · Pausada"}
                      </span>
                      {item.priceIncrease && (
                        <span>
                          Reajuste: de {formatBRL(item.priceIncrease.previousAmount.amount)} para{" "}
                          {formatBRL(item.priceIncrease.newAmount.amount)}
                        </span>
                      )}
                    </span>
                    <strong>{formatBRL(item.amount.amount)}</strong>
                  </li>
                ))}
              </ul>
            )}
          </section>

          <section className={base.purposeSection} aria-labelledby="subscriptions-suggestions">
            <div className={base.sectionHeader}>
              <h2 id="subscriptions-suggestions">Sugestões</h2>
              <p>Cobranças que se repetiram nos últimos meses.</p>
            </div>
            {data.suggestions.length === 0 ? (
              <p className={base.emptyState}>Nenhuma sugestão no momento.</p>
            ) : (
              <ul className={styles.list}>
                {data.suggestions.map((suggestion) => (
                  <li key={`${suggestion.envelopeId}:${suggestion.description}`} className={styles.row}>
                    <span className={styles.text}>
                      <strong>{suggestion.description}</strong>
                      <span>
                        {suggestion.envelopeName} · dia {suggestion.dayOfMonth} ·{" "}
                        {formatBRL(suggestion.amount.amount)}
                      </span>
                    </span>
                    <span className={styles.actions}>
                      <Button
                        aria-label={`Aceitar ${suggestion.description}`}
                        onClick={() => setAccepting(suggestion)}
                      >
                        Aceitar
                      </Button>
                      <Button
                        variant="secondary"
                        aria-label={`Ignorar ${suggestion.description}`}
                        onClick={() => void dismiss(suggestion)}
                      >
                        Ignorar
                      </Button>
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </section>

          <section className={base.purposeSection} aria-labelledby="subscriptions-bills">
            <div className={base.sectionHeader}>
              <h2 id="subscriptions-bills">Contas do mês</h2>
              <div className={styles.actions}>
                <Button variant="secondary" aria-label="Mês anterior" onClick={() => setMonth(shiftMonth(month, -1))}>
                  ‹
                </Button>
                <strong aria-live="polite">{formatMonthLabel(month)}</strong>
                <Button variant="secondary" aria-label="Próximo mês" onClick={() => setMonth(shiftMonth(month, 1))}>
                  ›
                </Button>
              </div>
            </div>
            {bills === null ? (
              <p className={base.emptyState}>Buscando as contas…</p>
            ) : bills.length === 0 ? (
              <p className={base.emptyState}>Nenhuma conta neste mês.</p>
            ) : (
              <ul className={styles.list}>
                {bills.map((bill, index) => (
                  <li key={`${bill.date}:${bill.envelopeId}:${index}`} className={styles.row}>
                    <span className={styles.text}>
                      <strong>{bill.title}</strong>
                      <span>
                        {formatDateLabel(bill.date)} · {bill.envelopeName} · {STATUS_LABELS[bill.status]}
                      </span>
                    </span>
                    <strong>{formatBRL(bill.amount.amount)}</strong>
                  </li>
                ))}
              </ul>
            )}
          </section>
        </>
      )}
      <Dialog open={accepting !== null} onClose={() => setAccepting(null)} title="Aceitar sugestão">
        {accepting && (
          <AcceptForm
            suggestion={accepting}
            onCancel={() => setAccepting(null)}
            onSubmit={async (amount, dayOfMonth) => {
              await api.acceptSubscriptionSuggestion({
                envelopeId: accepting.envelopeId,
                description: accepting.description,
                amount: { amount, currency: "BRL" },
                dayOfMonth,
              });
              setAccepting(null);
              reload();
            }}
          />
        )}
      </Dialog>
    </AppShell>
  );
}

function AcceptForm({
  suggestion,
  onCancel,
  onSubmit,
}: {
  suggestion: SubscriptionSuggestionDTO;
  onCancel(): void;
  onSubmit(amount: string, dayOfMonth: number): Promise<void>;
}) {
  const [amount, setAmount] = useState(formatBRLInputMask(suggestion.amount.amount));
  const [day, setDay] = useState(String(suggestion.dayOfMonth));
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    const plain = maskToPlain(amount);
    const dayOfMonth = Number(day);
    if (!isValidBRL(plain) || plain === "0.00" || !Number.isInteger(dayOfMonth) || dayOfMonth < 1 || dayOfMonth > 31) {
      setError("Informe um valor positivo e um dia de 1 a 31.");
      return;
    }
    setBusy(true);
    try {
      await onSubmit(plain, dayOfMonth);
    } catch {
      setError("Não foi possível aceitar a sugestão. Tente novamente.");
      setBusy(false);
    }
  }

  return (
    <form className={base.dialogForm} onSubmit={submit}>
      <p>
        {suggestion.description} vira uma recorrência da verba {suggestion.envelopeName}.
      </p>
      {error && <Notice tone="danger">{error}</Notice>}
      <Field id="accept-amount" label="Valor (BRL)">
        <input inputMode="decimal" value={amount} onChange={(event) => setAmount(formatBRLInputMask(event.target.value))} />
      </Field>
      <Field id="accept-day" label="Dia do mês">
        <input type="number" min="1" max="31" value={day} onChange={(event) => setDay(event.target.value)} />
      </Field>
      <div className={base.dialogFormActions}>
        <Button variant="secondary" onClick={onCancel}>
          Cancelar
        </Button>
        <Button type="submit" busy={busy}>
          Confirmar
        </Button>
      </div>
    </form>
  );
}
