"use client";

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
  const { modules, loading, save } = useOptionalModules();
  if (loading || modules[module]) return null;

  async function showInMenu() {
    try {
      await save({ ...modules, [module]: true });
    } catch {
      // O aviso permanece para a pessoa tentar de novo.
    }
  }

  return (
    <Notice tone="info">
      <div className={styles.row}>
        <span>{COPY[module]}</span>
        <span className={styles.actions}>
          <Button variant="secondary" onClick={() => void showInMenu()}>Mostrar no menu</Button>
          {module === "carteira" && (
            <Link className={styles.back} href="/">Voltar para Orçamento</Link>
          )}
        </span>
      </div>
    </Notice>
  );
}
