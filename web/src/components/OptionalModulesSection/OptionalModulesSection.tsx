"use client";

import { useRef, useState } from "react";
import { useOptionalModules } from "../../hooks/optional-modules";
import type { OptionalModulePreferencesDTO } from "../../lib/api";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import styles from "./OptionalModulesSection.module.css";

const OPTIONS: Array<{ key: keyof OptionalModulePreferencesDTO; label: string }> = [
  { key: "carteira", label: "Carteira (Patrimônio)" },
  { key: "business", label: "Negócio (MEI / autônomo)" },
  { key: "agents", label: "Agentes de IA" },
];

export function OptionalModulesSection() {
  const { modules, loading, error, refresh, save } = useOptionalModules();
  const [busy, setBusy] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);
  const [announcement, setAnnouncement] = useState("");
  const [draft, setDraft] = useState<OptionalModulePreferencesDTO | null>(null);
  const busyRef = useRef(false);
  const current = draft ?? modules;

  async function toggle(key: keyof OptionalModulePreferencesDTO, checked: boolean) {
    if (busyRef.current) return;
    const next = { ...current, [key]: checked };
    busyRef.current = true;
    setDraft(next);
    setBusy(true);
    setSaveError(null);
    try {
      await save(next);
      setDraft(null);
      const label = OPTIONS.find((option) => option.key === key)?.label ?? key;
      setAnnouncement(checked ? `${label} passou a aparecer no menu.` : `${label} foi ocultado do menu.`);
    } catch {
      setDraft(null);
      setSaveError("Não foi possível salvar os módulos. Tente novamente.");
    } finally {
      busyRef.current = false;
      setBusy(false);
    }
  }

  if (error && !loading) {
    return (
      <section className={styles.section} aria-labelledby="optional-modules-title">
        <h2 id="optional-modules-title" className={styles.title}>Módulos opcionais</h2>
        <Notice tone="danger">
          Não foi possível carregar os módulos.{" "}
          <Button variant="text" onClick={refresh}>Tentar novamente</Button>
        </Notice>
      </section>
    );
  }

  return (
    <section className={styles.section} aria-labelledby="optional-modules-title">
      <header className={styles.header}>
        <h2 id="optional-modules-title" className={styles.title}>Módulos opcionais</h2>
        <p className={styles.muted}>
          Escolha quais áreas avançadas aparecem no menu. Ocultar um módulo não apaga seus dados — você pode reativar quando quiser ou acessar pelo endereço direto.
        </p>
      </header>

      {loading ? (
        <p className={styles.muted} role="status">Carregando módulos…</p>
      ) : (
        <fieldset className={styles.types} aria-busy={busy || undefined}>
          <legend className={styles.legend}>Áreas avançadas</legend>
          {OPTIONS.map((option) => (
            <label key={option.key} className={styles.option}>
              <input
                type="checkbox"
                checked={current[option.key]}
                onChange={(event) => void toggle(option.key, event.target.checked)}
              />
              <span className={styles.optionText}>
                <strong>{option.label}</strong>
              </span>
            </label>
          ))}
        </fieldset>
      )}

      <div aria-live="polite" className={styles.srOnly}>{announcement}</div>
      {saveError && <Notice tone="danger">{saveError}</Notice>}
    </section>
  );
}
