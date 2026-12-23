import type { EnvelopeContext } from "../../lib/api";
import styles from "../VerbasPage/Verbas.module.css";

export type ContextChoice = "ALL" | EnvelopeContext;

const TABS: { key: ContextChoice; label: string }[] = [
  { key: "ALL", label: "Tudo" },
  { key: "PERSONAL", label: "Pessoal" },
  { key: "BUSINESS", label: "Negócio" },
];

export function inContext<T extends { context?: EnvelopeContext }>(items: T[], choice: ContextChoice): T[] {
  return choice === "ALL" ? items : items.filter((item) => (item.context ?? "PERSONAL") === choice);
}

/** Só aparece com perfil de negócio ativo (ADR-0048). */
export function ContextFilter({ active, onChange }: { active: ContextChoice; onChange(choice: ContextChoice): void }) {
  return (
    <div className={styles.tabs} role="tablist" aria-label="Filtrar por contexto">
      {TABS.map((tab) => (
        <button
          key={tab.key}
          type="button"
          role="tab"
          aria-selected={active === tab.key}
          className={styles.tab}
          onClick={() => onChange(tab.key)}
        >
          {tab.label}
        </button>
      ))}
    </div>
  );
}
