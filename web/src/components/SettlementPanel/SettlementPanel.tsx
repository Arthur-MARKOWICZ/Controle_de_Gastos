"use client";

import { useCallback, useEffect, useState } from "react";
import { ApiError, type ApiClient, type SettlementDTO } from "../../lib/api";
import { formatMoney } from "../../lib/money";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import styles from "../SharedEnvelopeManagement/SharedEnvelopeManagement.module.css";

type Props = {
  client: ApiClient;
  envelopeId: string;
  /** Sem período, o acerto cobre a viagem inteira. */
  from?: string;
  to?: string;
  names: Record<string, string>;
  currentUserId: string;
};

export function SettlementPanel({ client, envelopeId, from, to, names, currentUserId }: Props) {
  const [settlement, setSettlement] = useState<SettlementDTO | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const name = (id: string) => names[id] ?? "Participante";

  const load = useCallback(() => {
    return client.getSettlement(envelopeId, from, to)
      .then((loaded) => {
        setSettlement(loaded);
        setError(null);
      })
      .catch((failure: unknown) =>
        setError(failure instanceof ApiError && failure.code === "INCOME_CONSENT_MISSING"
          ? "Faltam consentimentos de renda para calcular o acerto."
          : "Não foi possível carregar o acerto."));
  }, [client, envelopeId, from, to]);

  useEffect(() => {
    void load();
  }, [load]);

  async function receive(payerId: string, amount: string) {
    setBusy(true);
    try {
      await client.registerSettlementPayment(envelopeId, { payerId, amount });
      await load();
    } catch (failure) {
      setError(failure instanceof ApiError ? failure.detail : "Não foi possível registrar o recebimento.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={styles.panel} aria-label="Acerto de contas">
      <h3 className={styles.heading}>Acerto de contas</h3>
      {error && <Notice tone="danger">{error}</Notice>}
      {settlement && settlement.transfers.length === 0 && <p className={styles.muted}>{from ? "Tudo acertado neste período." : "Tudo acertado nesta viagem."}</p>}
      {settlement && settlement.transfers.length > 0 && (
        <ul className={styles.list}>
          {settlement.transfers.map((transfer) => (
            <li key={`${transfer.from}-${transfer.to}`} className={styles.row}>
              <span>{name(transfer.from)} deve {formatMoney(transfer.amount, settlement.currency ?? "BRL")} a {name(transfer.to)}</span>
              {transfer.to === currentUserId && (
                <Button disabled={busy} onClick={() => void receive(transfer.from, transfer.amount)}>
                  Registrar recebimento
                </Button>
              )}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
