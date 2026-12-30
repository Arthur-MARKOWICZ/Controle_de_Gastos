"use client";

import { useEffect, useMemo, useState } from "react";
import type { ApiClient, CurrencyCode } from "../../lib/api";
import { currentMonthSaoPaulo } from "../../lib/dates";
import { ApprovalsPanel } from "../ApprovalsPanel/ApprovalsPanel";
import { IncomeConsentPanel } from "../IncomeConsentPanel/IncomeConsentPanel";
import { SettlementPanel } from "../SettlementPanel/SettlementPanel";
import { SharingRulesPanel } from "../SharingRulesPanel/SharingRulesPanel";
import { SplitPanel } from "../SplitPanel/SplitPanel";
import styles from "./SharedEnvelopeManagement.module.css";

type Props = {
  client: ApiClient;
  envelopeId: string;
  isOwner: boolean;
  currentUserId: string;
  view?: "approvals";
  /** Só em viagem: sem opções de renda e com o acerto da viagem inteira (ADR-0056). */
  travelCurrency?: CurrencyCode;
};

function monthRange(month: string) {
  const [year, number] = month.split("-").map(Number);
  const last = new Date(Date.UTC(year, number, 0)).getUTCDate();
  return { from: `${month}-01`, to: `${month}-${String(last).padStart(2, "0")}` };
}

/** Regras, consentimento, divisão, acerto e aprovações de uma verba compartilhada (ADR-0041). */
export function SharedEnvelopeManagement({ client, envelopeId, isOwner, currentUserId, view, travelCurrency }: Props) {
  const month = currentMonthSaoPaulo();
  const { from, to } = useMemo(() => monthRange(month), [month]);
  const [emails, setEmails] = useState<Record<string, string>>({});

  // Só o proprietário lista participantes; para os demais os nomes caem em "Participante".
  useEffect(() => {
    if (!isOwner) return;
    let active = true;
    void client.listParticipants(envelopeId)
      .then((page) => active && setEmails(Object.fromEntries(page.items.map((item) => [item.userId, item.email]))))
      .catch(() => undefined);
    return () => {
      active = false;
    };
  }, [client, envelopeId, isOwner]);

  const names = useMemo(() => ({ ...emails, [currentUserId]: "Você" }), [emails, currentUserId]);

  if (view === "approvals") {
    return <ApprovalsPanel client={client} envelopeId={envelopeId} isOwner={isOwner} names={names} />;
  }

  return (
    <div className={styles.panel}>
      <SharingRulesPanel client={client} envelopeId={envelopeId} isOwner={isOwner} travelCurrency={travelCurrency} />
      {!travelCurrency && (
        <>
          <IncomeConsentPanel client={client} envelopeId={envelopeId} />
          <SplitPanel client={client} envelopeId={envelopeId} month={month} names={names} />
        </>
      )}
      <SettlementPanel client={client} envelopeId={envelopeId} from={travelCurrency ? undefined : from}
        to={travelCurrency ? undefined : to} names={names} currentUserId={currentUserId} />
      <ApprovalsPanel client={client} envelopeId={envelopeId} isOwner={isOwner} names={names} />
    </div>
  );
}
