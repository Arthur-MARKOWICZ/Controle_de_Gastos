"use client";

import { useCallback, useEffect, useState } from "react";
import type { ApiClient, EnvelopeDTO, MonthClosingDTO } from "../../lib/api";
import { MonthClosingWizard } from "./MonthClosingWizard";

type Props = {
  client: ApiClient;
  envelopes: EnvelopeDTO[];
  /** Após ack/actions bem-sucedidos (ex.: refrescar saldos). */
  onSettled?(): void;
};

/**
 * Gatilho do ritual na Visão geral: GET month-closing; se pending, abre o wizard.
 * Participante recebe pending=false da API e não vê o ritual do dono.
 * Após ack, não reabre na mesma sessão.
 */
export function MonthClosingGate({ client, envelopes, onSettled }: Props) {
  const [closing, setClosing] = useState<MonthClosingDTO | null>(null);
  const [ackedMonths, setAckedMonths] = useState<ReadonlySet<string>>(() => new Set());

  const load = useCallback(() => {
    void Promise.resolve()
      .then(() => client.getMonthClosing())
      .then((data) => {
        if (!data.pending || ackedMonths.has(data.month)) {
          setClosing(null);
          return;
        }
        setClosing(data);
      })
      .catch(() => {
        // Falha silenciosa: overview continua utilizável sem o ritual.
        setClosing(null);
      });
  }, [client, ackedMonths]);

  useEffect(() => {
    const timer = window.setTimeout(() => load(), 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  if (!closing) return null;

  return (
    <MonthClosingWizard
      client={client}
      closing={closing}
      envelopes={envelopes}
      onDismissed={() => {
        setAckedMonths((prev) => new Set(prev).add(closing.month));
        setClosing(null);
        onSettled?.();
      }}
    />
  );
}
