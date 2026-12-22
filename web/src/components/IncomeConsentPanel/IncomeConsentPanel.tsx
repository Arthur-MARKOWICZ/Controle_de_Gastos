"use client";

import { useEffect, useState } from "react";
import { ApiError, type ApiClient, type IncomeConsentDTO } from "../../lib/api";
import { Notice } from "../ui/Notice";
import styles from "../SharedEnvelopeManagement/SharedEnvelopeManagement.module.css";

type Props = { client: ApiClient; envelopeId: string; initial?: IncomeConsentDTO };

/** Dois consentimentos separados e revogáveis sobre a renda (LGPD, ADR-0041); desligados por padrão. */
export function IncomeConsentPanel({ client, envelopeId, initial }: Props) {
  const [consent, setConsent] = useState<IncomeConsentDTO>(initial ?? { useInSplit: false, showAmount: false });
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  // O estado salvo pertence ao próprio usuário (dono ou participante); sem ele a caixa mentiria "desmarcada".
  useEffect(() => {
    if (initial) return;
    let active = true;
    client.getIncomeConsent(envelopeId)
      .then((saved) => active && setConsent(saved))
      .catch(() => active && setError("Não foi possível carregar o consentimento."));
    return () => {
      active = false;
    };
  }, [client, envelopeId, initial]);

  async function change(next: IncomeConsentDTO) {
    const previous = consent;
    setConsent(next); // otimista: a opção de exibir já reflete o uso consentido
    setBusy(true);
    setError(null);
    try {
      setConsent(await client.updateIncomeConsent(envelopeId, next));
    } catch (failure) {
      setConsent(previous);
      setError(failure instanceof ApiError ? failure.detail : "Não foi possível salvar o consentimento.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={styles.panel} aria-label="Consentimento de renda">
      <h3 className={styles.heading}>Minha renda</h3>
      <p className={styles.muted}>
        Sua renda só entra na divisão se você consentir, e só é mostrada aos outros se você autorizar também.
        Com poucos participantes, sua renda pode ser inferida pelo percentual e pelas partes da divisão.
        Você revoga quando quiser.
      </p>
      {error && <Notice tone="danger">{error}</Notice>}
      <div className={styles.fields}>
        <label className={styles.check}>
          <input type="checkbox" checked={consent.useInSplit} disabled={busy}
            onChange={(event) => void change({ useInSplit: event.target.checked, showAmount: event.target.checked && consent.showAmount })} />
          Usar minha renda na divisão
        </label>
        <label className={styles.check}>
          <input type="checkbox" checked={consent.showAmount} disabled={!consent.useInSplit}
            onChange={(event) => void change({ useInSplit: true, showAmount: event.target.checked })} />
          Mostrar o valor da minha renda aos outros participantes
        </label>
      </div>
    </section>
  );
}
