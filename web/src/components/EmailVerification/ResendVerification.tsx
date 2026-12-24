"use client";

import { useState } from "react";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";

export function ResendVerification({ onResend }: { onResend(): Promise<void> }) {
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<"sent" | "failed" | null>(null);

  async function resend() {
    setBusy(true);
    setResult(null);
    try {
      await onResend();
      setResult("sent");
    } catch {
      setResult("failed");
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <Button disabled={busy} onClick={() => void resend()}>
        {busy ? "Enviando…" : "Reenviar link"}
      </Button>
      {result === "sent" && <Notice tone="success">Enviamos um novo link para o seu e-mail.</Notice>}
      {result === "failed" && <Notice tone="danger">Não foi possível reenviar o link. Tente novamente.</Notice>}
    </>
  );
}
