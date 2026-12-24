"use client";

import { FormEvent, useEffect, useMemo, useState } from "react";
import { useAuth } from "../../auth/auth-context";
import type { LoginMethods, OAuthProviderName } from "../../auth/auth-client";
import { createApiClient } from "../../lib/api";
import { Button } from "../ui/Button";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import styles from "./AccountDeletionPanel.module.css";

const CONFIRMATION = "EXCLUIR";
const WARNING =
  "Esta ação é irreversível. Os seus dados pessoais e financeiros serão excluídos. " +
  "Acertos em verbas compartilhadas de outras pessoas permanecem no histórico, ligados só à conta anonimizada.";

function readReauthTokenFromUrl(): string | null {
  if (typeof window === "undefined") return null;
  return new URLSearchParams(window.location.search).get("reauthToken");
}

function navigateTo(url: string) {
  window.location.assign(url);
}

export function AccountDeletionPanel({ onDeleted }: { onDeleted(): void }) {
  const { client } = useAuth();
  const api = useMemo(() => createApiClient(client), [client]);
  const [methods, setMethods] = useState<LoginMethods | null>(null);
  const [confirmation, setConfirmation] = useState("");
  const [password, setPassword] = useState("");
  const [reauthToken] = useState<string | null>(readReauthTokenFromUrl);
  const [open, setOpen] = useState(() => readReauthTokenFromUrl() != null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    client.loginMethods().then((value) => {
      if (active) setMethods(value);
    }).catch(() => {
      if (active) setError("Não foi possível carregar os métodos de login.");
    });
    return () => {
      active = false;
    };
  }, [client]);

  useEffect(() => {
    const params = new URLSearchParams(window.location.search);
    if (!params.get("reauthToken")) return;
    params.delete("reauthToken");
    const next = `${window.location.pathname}${params.toString() ? `?${params}` : ""}`;
    window.history.replaceState({}, "", next);
  }, []);

  const confirmed = confirmation === CONFIRMATION;
  const socialOnly = methods != null && !methods.hasPassword;

  async function startReauth(provider: OAuthProviderName) {
    setError(null);
    try {
      navigateTo(await api.startOAuthReauth(provider));
    } catch {
      setError("Não foi possível iniciar a reautenticação. Tente de novo.");
    }
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!confirmed || !methods) return;
    setBusy(true);
    setError(null);
    try {
      if (methods.hasPassword) {
        await api.deleteAccount({ password });
      } else if (reauthToken) {
        await api.deleteAccount({ reauthToken });
      } else {
        setError("Reautentique com o provedor conectado antes de excluir.");
        return;
      }
      onDeleted();
    } catch {
      setError("Não foi possível excluir a conta. Confira a confirmação e tente de novo.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={styles.panel} aria-labelledby="excluir-conta-titulo">
      <h2 id="excluir-conta-titulo">Excluir conta</h2>
      <Notice tone="warning">
        <p className={styles.warning}>{WARNING}</p>
      </Notice>
      {!open ? (
        <Button variant="danger" onClick={() => setOpen(true)}>
          Excluir minha conta
        </Button>
      ) : (
        <form onSubmit={(event) => void submit(event)}>
          <Field id="confirmacao-exclusao" label="Digite EXCLUIR para confirmar">
            <input
              value={confirmation}
              onChange={(event) => setConfirmation(event.target.value)}
              autoComplete="off"
            />
          </Field>
          {methods?.hasPassword && (
            <Field id="senha-exclusao" label="Senha atual">
              <input
                type="password"
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                autoComplete="current-password"
              />
            </Field>
          )}
          {socialOnly && (
            <div className={styles.providers}>
              {reauthToken ? (
                <p role="status">Reautenticação concluída. Confirme a exclusão.</p>
              ) : (
                methods.linkedProviders.map((provider) => (
                  <Button key={provider} variant="secondary" onClick={() => void startReauth(provider)}>
                    Reautenticar com {provider === "google" ? "Google" : "GitHub"}
                  </Button>
                ))
              )}
            </div>
          )}
          <div className={styles.actions}>
            <Button variant="secondary" type="button" onClick={() => setOpen(false)}>
              Cancelar
            </Button>
            <Button variant="danger" type="submit" busy={busy} disabled={!confirmed || (socialOnly && !reauthToken)}>
              Excluir definitivamente
            </Button>
          </div>
        </form>
      )}
      {error && <Notice tone="danger">{error}</Notice>}
    </section>
  );
}
