"use client";

import { useState } from "react";
import { useAuth } from "../../auth/auth-context";
import { createApiClient } from "../../lib/api";
import { todaySaoPaulo } from "../../lib/dates";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import styles from "./DataExportPanel.module.css";

export function DataExportPanel() {
  const { client } = useAuth();
  const [asking, setAsking] = useState(false);
  const [busy, setBusy] = useState(false);
  const [failed, setFailed] = useState(false);

  async function download() {
    setAsking(false);
    setBusy(true);
    setFailed(false);
    try {
      const blob = await createApiClient(client).exportPersonalData();
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = `verbas-meus-dados-${todaySaoPaulo()}.json`;
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 0);
    } catch {
      setFailed(true);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className={styles.panel}>
      {asking ? (
        <div className={styles.confirm} role="group" aria-label="Confirmar cópia">
          <p>
            O arquivo contém seus dados financeiros. Guarde em local seguro; ele não serve para restaurar a
            conta.
          </p>
          <Button variant="secondary" onClick={() => setAsking(false)}>
            Cancelar
          </Button>
          <Button onClick={() => void download()}>Baixar</Button>
        </div>
      ) : (
        <Button variant="secondary" busy={busy} onClick={() => setAsking(true)}>
          Baixar cópia dos meus dados
        </Button>
      )}
      {failed && <Notice tone="danger">Não foi possível baixar a cópia. Tente de novo.</Notice>}
    </div>
  );
}
