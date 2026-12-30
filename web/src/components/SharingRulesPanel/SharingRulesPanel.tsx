"use client";

import { useEffect, useState } from "react";
import { ApiError, type ApiClient, type CurrencyCode, type ParticipantDTO, type SharingRulesDTO, type SplitMode } from "../../lib/api";
import { currencySymbol, isValidBRL, parseBRLInput } from "../../lib/money";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import styles from "../SharedEnvelopeManagement/SharedEnvelopeManagement.module.css";

type Props = {
  client: ApiClient;
  envelopeId: string;
  isOwner: boolean;
  /** Moeda da viagem: divisão só em partes iguais e limites nessa moeda (ADR-0056). */
  travelCurrency?: CurrencyCode;
};

/** Valor digitado em pt-BR → string decimal da API; vazio vira nulo; `undefined` quando inválido. */
function toDecimal(input: string): string | null | undefined {
  const plain = parseBRLInput(input);
  if (plain === "") return null;
  return isValidBRL(plain) ? plain : undefined;
}

function toInput(value: string | null | undefined) {
  return value ? value.replace(".", ",") : "";
}

type Draft = { profile: "MEMBER" | "DEPENDENT"; limit: string; allowance: string };

type ProfileRowProps = { client: ApiClient; envelopeId: string; participant: ParticipantDTO; unit: string };

function ProfileRow({ client, envelopeId, participant, unit }: ProfileRowProps) {
  const [draft, setDraft] = useState<Draft>({
    profile: participant.profile ?? "MEMBER",
    limit: toInput(participant.approvalLimit),
    allowance: toInput(participant.monthlyAllowance),
  });
  const [message, setMessage] = useState<{ tone: "success" | "danger"; text: string } | null>(null);
  const [busy, setBusy] = useState(false);

  async function save() {
    const approvalLimit = toDecimal(draft.limit);
    const monthlyAllowance = toDecimal(draft.allowance);
    if (approvalLimit === undefined || monthlyAllowance === undefined) {
      setMessage({ tone: "danger", text: "Informe valores com duas casas decimais, como 150,00." });
      return;
    }
    setBusy(true);
    setMessage(null);
    try {
      const saved = await client.setParticipantProfile(envelopeId, participant.userId, {
        profile: draft.profile,
        approvalLimit,
        monthlyAllowance,
      });
      setDraft({ profile: saved.profile ?? draft.profile, limit: toInput(saved.approvalLimit), allowance: toInput(saved.monthlyAllowance) });
      setMessage({ tone: "success", text: "Perfil salvo." });
    } catch (failure) {
      setMessage({ tone: "danger", text: failure instanceof ApiError ? failure.detail : "Não foi possível salvar o perfil." });
    } finally {
      setBusy(false);
    }
  }

  return (
    <li className={styles.row}>
      <div className={styles.fields}>
        <strong>{participant.email}</strong>
        <label>
          Perfil de {participant.email}
          <select value={draft.profile} onChange={(event) => setDraft({ ...draft, profile: event.target.value as Draft["profile"] })}>
            <option value="MEMBER">Membro</option>
            <option value="DEPENDENT">Dependente</option>
          </select>
        </label>
        <label>
          Limite por lançamento{unit} de {participant.email}
          <input inputMode="decimal" value={draft.limit} placeholder="Sem limite próprio"
            onChange={(event) => setDraft({ ...draft, limit: event.target.value })} />
        </label>
        <label>
          Mesada{unit} de {participant.email}
          <input inputMode="decimal" value={draft.allowance} placeholder="Sem mesada"
            onChange={(event) => setDraft({ ...draft, allowance: event.target.value })} />
        </label>
        {draft.profile === "DEPENDENT" && (
          <p className={styles.muted}>Dependente sai da divisão e do acerto; mudar o perfil altera os acertos do período.</p>
        )}
        {message && <Notice tone={message.tone}>{message.text}</Notice>}
      </div>
      <Button disabled={busy} onClick={() => void save()} aria-label={`Salvar perfil de ${participant.email}`}>
        Salvar perfil
      </Button>
    </li>
  );
}

export function SharingRulesPanel({ client, envelopeId, isOwner, travelCurrency }: Props) {
  const unit = travelCurrency ? ` (${currencySymbol(travelCurrency)})` : "";
  const [rules, setRules] = useState<SharingRulesDTO | null>(null);
  const [threshold, setThreshold] = useState("");
  const [participants, setParticipants] = useState<ParticipantDTO[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!isOwner) return;
    let active = true;
    void Promise.all([client.getSharingRules(envelopeId), client.listParticipants(envelopeId)])
      .then(([loaded, page]) => {
        if (!active) return;
        setRules(loaded);
        setThreshold(toInput(loaded.approvalThreshold));
        setParticipants(page.items);
      })
      .catch(() => active && setError("Não foi possível carregar as regras."));
    return () => {
      active = false;
    };
  }, [client, envelopeId, isOwner]);

  if (!isOwner) return null;

  async function save() {
    const approvalThreshold = toDecimal(threshold);
    if (approvalThreshold === undefined || !rules) {
      setError("Informe o limite com duas casas decimais, como 200,00.");
      return;
    }
    setBusy(true);
    setError(null);
    setSaved(false);
    try {
      const confirmed = await client.updateSharingRules(envelopeId, { splitMode: rules.splitMode, approvalThreshold });
      setRules(confirmed);
      setThreshold(toInput(confirmed.approvalThreshold));
      setSaved(true);
    } catch (failure) {
      setError(failure instanceof ApiError ? failure.detail : "Não foi possível salvar as regras.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={styles.panel} aria-label="Regras de compartilhamento">
      <h3 className={styles.heading}>Regras da verba</h3>
      {error && <Notice tone="danger">{error}</Notice>}
      {saved && <Notice tone="success">Regras salvas.</Notice>}
      {rules && (
        <div className={styles.fields}>
          {travelCurrency ? (
            <p>Divisão em partes iguais entre quem viaja.</p>
          ) : (
          <label>
            Modo de divisão
            <select value={rules.splitMode}
              onChange={(event) => setRules({ ...rules, splitMode: event.target.value as SplitMode })}>
              <option value="EQUAL">Igualitária</option>
              <option value="INCOME_PROPORTIONAL">Proporcional à renda</option>
            </select>
          </label>
          )}
          <label>
            Limite de aprovação{unit}
            <input inputMode="decimal" value={threshold} placeholder="Sem limite"
              onChange={(event) => setThreshold(event.target.value)} />
          </label>
          <div className={styles.actions}>
            <Button disabled={busy} onClick={() => void save()}>Salvar regras</Button>
          </div>
        </div>
      )}
      <ul className={styles.list}>
        {participants.map((participant) => (
          <ProfileRow key={participant.userId} client={client} envelopeId={envelopeId} participant={participant} unit={unit} />
        ))}
      </ul>
    </section>
  );
}
