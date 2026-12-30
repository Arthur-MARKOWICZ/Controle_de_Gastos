"use client";

import { FormEvent, useCallback, useEffect, useRef, useState } from "react";
import type { ApiClient, CurrencyCode, ParticipantDTO } from "../../lib/api";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import { SharedEnvelopeManagement } from "../SharedEnvelopeManagement/SharedEnvelopeManagement";
import styles from "./ParticipantsPanel.module.css";

type Props = {
  client: ApiClient;
  envelopeId: string;
  envelopeName: string;
  onClose(): void;
  /** Quando informado, habilita regras, divisão, acerto e aprovações (ADR-0041). */
  currentUserId?: string;
  /** Só em viagem: a seção de regras e acerto já abre (ADR-0056). */
  travelCurrency?: CurrencyCode;
};

export function ParticipantsPanel({ client, envelopeId, envelopeName, onClose, currentUserId, travelCurrency }: Props) {
  const [items, setItems] = useState<ParticipantDTO[]>([]);
  const [email, setEmail] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [showAdvanced, setShowAdvanced] = useState(Boolean(travelCurrency));
  const openedByUser = useRef(false);
  const advancedRef = useRef<HTMLElement>(null);

  // A seção abre abaixo da dobra do drawer: leva a vista e o foco até ela.
  useEffect(() => {
    if (!showAdvanced || !openedByUser.current) return;
    advancedRef.current?.scrollIntoView?.({ behavior: "smooth", block: "start" });
    advancedRef.current?.querySelector<HTMLElement>("h3")?.focus();
  }, [showAdvanced]);

  const load = useCallback(() => {
    setError(null);
    void client.listParticipants(envelopeId)
      .then((page) => setItems(page.items))
      .catch(() => setError("Não foi possível carregar os participantes."));
  }, [client, envelopeId]);

  useEffect(() => {
    const timer = window.setTimeout(() => load(), 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  async function invite(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const created = await client.inviteParticipant(envelopeId, email.trim());
      setItems((current) => {
        if (current.some((item) => item.userId === created.userId)) return current;
        return [...current, created];
      });
      setEmail("");
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Não foi possível convidar.");
    } finally {
      setBusy(false);
    }
  }

  async function remove(userId: string) {
    setBusy(true);
    setError(null);
    try {
      await client.removeParticipant(envelopeId, userId);
      setItems((current) => current.filter((item) => item.userId !== userId));
    } catch {
      setError("Não foi possível remover o participante.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className={styles.panel}>
      <p className={styles.lead}>
        Convidados veem <strong>{envelopeName}</strong> e registram gastos. Só você {travelCurrency ? "edita" : "abastece"}, convida e encerra.
      </p>

      {error && <Notice tone="danger">{error}</Notice>}

      <ul className={styles.list}>
        {items.length === 0 && (
          <li className={styles.empty}>Nenhum participante ainda.</li>
        )}
        {items.map((item) => (
          <li key={item.userId} className={styles.item}>
            <span>
              {item.email}
              {item.profile && <> · <span className={styles.profile}>{item.profile === "DEPENDENT" ? "Dependente" : "Membro"}</span></>}
            </span>
            <Button variant="text" disabled={busy} onClick={() => void remove(item.userId)}>
              Remover
            </Button>
          </li>
        ))}
      </ul>

      <form className={styles.form} onSubmit={(event) => void invite(event)}>
        <label htmlFor="invite-email">E-mail da pessoa (conta já verificada)</label>
        <input
          id="invite-email"
          type="email"
          required
          maxLength={254}
          value={email}
          onChange={(event) => setEmail(event.target.value)}
          disabled={busy}
        />
        <div className={styles.actions}>
          <Button type="submit" disabled={busy || !email.trim()}>
            {busy ? "Aguarde…" : "Convidar"}
          </Button>
          {currentUserId && (
            <Button type="button" variant="secondary" aria-expanded={showAdvanced}
              onClick={() => { openedByUser.current = true; setShowAdvanced((open) => !open); }}>
              Regras, divisão e acerto
            </Button>
          )}
          <Button type="button" variant="secondary" onClick={onClose} disabled={busy}>
            Fechar
          </Button>
        </div>
      </form>
      {currentUserId && showAdvanced && (
        <section ref={advancedRef} className={styles.panel} aria-labelledby="advanced-title">
          <h3 id="advanced-title" tabIndex={-1} className={styles.advancedTitle}>Regras, divisão e acerto</h3>
          <SharedEnvelopeManagement client={client} envelopeId={envelopeId} isOwner currentUserId={currentUserId}
            travelCurrency={travelCurrency} />
        </section>
      )}
    </div>
  );
}
