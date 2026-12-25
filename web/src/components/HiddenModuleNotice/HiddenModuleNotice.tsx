"use client";

import { useState } from "react";
import Link from "next/link";
import { useOptionalModules } from "../../hooks/optional-modules";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import styles from "./HiddenModuleNotice.module.css";

type ModuleKey = "carteira" | "business" | "agents";

const COPY: Record<ModuleKey, string> = {
  carteira: "A Carteira está oculta no menu. Os dados continuam disponíveis neste endereço.",
  business: "O Negócio está oculto no menu. Os dados continuam disponíveis neste endereço.",
  agents: "Os Agentes de IA estão ocultos no menu. Os dados continuam disponíveis neste endereço.",
};

export function HiddenModuleNotice({ module }: { module: ModuleKey }) {
  const { modules, loading, error, save } = useOptionalModules();
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState(false);
  if (loading || error || modules[module]) return null;

  async function showInMenu() {
    setSaving(true);
    setSaveError(false);
    try {
      await save({ ...modules, [module]: true });
    } catch {
      setSaveError(true);
    } finally {
      setSaving(false);
    }
  }

  return (
    <>
      <Notice tone="info">
        <div className={styles.row}>
          <span>{COPY[module]}</span>
          <span className={styles.actions}>
            <Button variant="secondary" busy={saving} onClick={() => void showInMenu()}>Mostrar no menu</Button>
            {module === "carteira" && (
              <Link className={styles.back} href="/">Voltar para Orçamento</Link>
            )}
          </span>
        </div>
      </Notice>
      {saveError && (
        <Notice tone="danger">Não foi possível atualizar o menu. Tente novamente.</Notice>
      )}
    </>
  );
}
