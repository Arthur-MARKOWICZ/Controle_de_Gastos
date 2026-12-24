"use client";

import { useEffect, useRef, useState } from "react";
import Link from "next/link";
import type { AuthClient, CurrentUser } from "../../auth/auth-client";
import { Notice } from "../ui/Notice";
import { ResendVerification } from "./ResendVerification";
import styles from "../PasswordRecovery/PasswordRecovery.module.css";

/** O link precisa sobreviver ao login (inclusive o social, que sai da página). */
export const VERIFICATION_TOKEN_KEY = "controle-gastos-email-verification";

type Status = "confirming" | "confirmed" | "invalid" | "failed" | "no-token";

export function VerifyEmail({ client, user }: { client: AuthClient; user: CurrentUser }) {
  const [status, setStatus] = useState<Status>("confirming");
  const started = useRef(false);

  useEffect(() => {
    if (started.current) return; // o token é de uso único
    started.current = true;
    const token = sessionStorage.getItem(VERIFICATION_TOKEN_KEY);
    void (token ? client.confirmEmail(token) : Promise.resolve(null))
      .then((confirmed) => {
        if (confirmed === null) return setStatus("no-token");
        sessionStorage.removeItem(VERIFICATION_TOKEN_KEY);
        setStatus(confirmed ? "confirmed" : "invalid");
      })
      .catch(() => setStatus("failed"));
  }, [client]);

  return (
    <main className={styles.page}>
      <section className={styles.card} aria-labelledby="verify-title">
        <h1 id="verify-title">Confirmação de e-mail</h1>
        <p className={styles.description}>{user.email}</p>
        {status === "confirming" && <p role="status">Confirmando…</p>}
        {status === "confirmed" && <Notice tone="success">Pronto: e-mail confirmado.</Notice>}
        {status === "invalid" && <Notice tone="danger">Este link é inválido ou expirou.</Notice>}
        {status === "failed" && <Notice tone="danger">Não foi possível confirmar agora. Recarregue a página para tentar de novo.</Notice>}
        {status === "no-token" && user.emailVerified && <Notice tone="success">Seu e-mail já está confirmado.</Notice>}
        {(status === "invalid" || (status === "no-token" && !user.emailVerified)) && (
          <ResendVerification onResend={() => client.requestEmailVerification()} />
        )}
        <Link className={styles.back} href="/">Ir para a visão geral</Link>
      </section>
    </main>
  );
}
