"use client";

import { useEffect, useState } from "react";
import { ApiError, type ApiClient, type SplitDTO } from "../../lib/api";
import { formatBRL } from "../../lib/money";
import { Notice } from "../ui/Notice";
import styles from "../SharedEnvelopeManagement/SharedEnvelopeManagement.module.css";

type Props = { client: ApiClient; envelopeId: string; month: string; names: Record<string, string> };

export function SplitPanel({ client, envelopeId, month, names }: Props) {
  const [split, setSplit] = useState<SplitDTO | null>(null);
  const [missing, setMissing] = useState<string[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    client.getSplit(envelopeId, month)
      .then((loaded) => {
        if (!active) return;
        setSplit(loaded);
        setMissing(null);
        setError(null);
      })
      .catch((failure: unknown) => {
        if (!active) return;
        setSplit(null);
        if (failure instanceof ApiError && failure.code === "INCOME_CONSENT_MISSING") {
          setMissing(failure.missingUserIds ?? []);
        } else {
          setError("Não foi possível carregar a divisão.");
        }
      });
    return () => {
      active = false;
    };
  }, [client, envelopeId, month]);

  return (
    <section className={styles.panel} aria-label="Divisão do mês">
      <h3 className={styles.heading}>Divisão do aporte</h3>
      {error && <Notice tone="danger">{error}</Notice>}
      {missing && (
        <Notice tone="warning">
          Falta o consentimento de renda de: {missing.map((id) => names[id] ?? "participante").join(", ")}.
        </Notice>
      )}
      {split?.percentage && <p className={styles.muted}>Cada membro contribui com {split.percentage.replace(".", ",")} % da renda.</p>}
      {split && (
        <ul className={styles.list}>
          {split.shares.map((share) => (
            <li key={share.userId} className={styles.row}>
              <span>{names[share.userId] ?? "Participante"}</span>
              <span>
                {formatBRL(share.share)}
                {share.income ? <span className={styles.muted}> · renda {formatBRL(share.income)}</span> : null}
              </span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
