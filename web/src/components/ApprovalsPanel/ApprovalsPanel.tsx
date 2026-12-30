"use client";

import { useEffect, useState } from "react";
import { ApiError, type ApiClient, type PendingExpenseDTO } from "../../lib/api";
import { formatMoney } from "../../lib/money";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import styles from "../SharedEnvelopeManagement/SharedEnvelopeManagement.module.css";

type Props = { client: ApiClient; envelopeId: string; isOwner: boolean; names: Record<string, string> };

/** Fila de gastos pendentes: o proprietário decide; o solicitante só acompanha os próprios. */
export function ApprovalsPanel({ client, envelopeId, isOwner, names }: Props) {
  const [items, setItems] = useState<PendingExpenseDTO[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let active = true;
    client.listApprovals(envelopeId)
      .then((page) => active && setItems(page.items.filter((item) => item.status === "PENDING")))
      .catch(() => active && setError("Não foi possível carregar as aprovações."));
    return () => {
      active = false;
    };
  }, [client, envelopeId]);

  async function decide(id: string, approve: boolean) {
    setBusy(true);
    setError(null);
    try {
      await (approve ? client.approveExpense(envelopeId, id) : client.rejectExpense(envelopeId, id));
      setItems((current) => current.filter((item) => item.id !== id));
    } catch (failure) {
      setError(failure instanceof ApiError ? failure.detail : "Não foi possível registrar a decisão.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={styles.panel} aria-label="Aprovação de gastos">
      <h3 className={styles.heading}>Gastos aguardando aprovação</h3>
      {error && <Notice tone="danger">{error}</Notice>}
      {items.length === 0 && <p className={styles.muted}>Nenhum gasto pendente.</p>}
      <ul className={styles.list}>
        {items.map((item) => (
          <li key={item.id} className={styles.row}>
            <span>
              {names[item.requesterId] ?? "Participante"} · {formatMoney(item.amount.amount, item.amount.currency)} · {item.occurredAt}
              {item.description ? ` · ${item.description}` : ""}
            </span>
            {isOwner && (
              <span className={styles.actions}>
                <Button disabled={busy} onClick={() => void decide(item.id, true)}>Aprovar</Button>
                <Button variant="secondary" disabled={busy} onClick={() => void decide(item.id, false)}>Rejeitar</Button>
              </span>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}
