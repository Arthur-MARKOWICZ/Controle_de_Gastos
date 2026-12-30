"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useRouter } from "next/navigation";
import { useAuth } from "../../auth/auth-context";
import {
  ApiError,
  createApiClient,
  type BudgetSplitDTO,
  type BudgetSplitPartDTO,
  type BudgetSplitPurpose,
  type BudgetSplitTemplate,
} from "../../lib/api";
import { BUDGET_SPLIT_TEMPLATES, partAmount, sumBRL, totalPercentage } from "../../lib/budget-split";
import { formatBRL, formatBRLInputMask, isValidBRL, maskToPlain, subtractBRL } from "../../lib/money";
import { AppShell } from "../AppShell/AppShell";
import { IncomeForm } from "../IncomeForm/IncomeForm";
import { Button } from "../ui/Button";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import { PageHeader } from "../ui/PageHeader";
import styles from "./BudgetSplitPage.module.css";

type Part = { key: number; name: string; purpose: BudgetSplitPurpose; wealthAllocation: boolean; percentage: string };
type Row = { key: number; part: number; name: string; purpose: BudgetSplitPurpose; amount: string };
type Step = "model" | "parts" | "review";

const PURPOSES: [BudgetSplitPurpose, string][] = [
  ["FIXED", "Compromisso fixo"],
  ["LIMIT", "Limite de gasto"],
  ["GOAL", "Meta de aporte"],
];

const mask = (plain: string) => formatBRLInputMask(plain.replace(".", ""));
const plain = (masked: string) => (isValidBRL(maskToPlain(masked)) ? maskToPlain(masked) : "0.00");
const percent = (part: Part) => Number(part.percentage || "0");

export function BudgetSplitPage({ email, onLogout }: { email: string; onLogout(): void }) {
  const router = useRouter();
  const { client } = useAuth();
  const api = useMemo(() => createApiClient(client), [client]);
  const nextKey = useRef(0);

  const [view, setView] = useState<BudgetSplitDTO | null>(null);
  const [loadError, setLoadError] = useState(false);
  const [step, setStep] = useState<Step>("model");
  const [template, setTemplate] = useState<BudgetSplitTemplate>("CUSTOM");
  const [parts, setParts] = useState<Part[]>([]);
  const [rows, setRows] = useState<Row[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const newKey = () => ++nextKey.current;
  const toPart = (part: BudgetSplitPartDTO): Part => ({
    ...part,
    key: newKey(),
    percentage: part.percentage ? String(part.percentage) : "",
  });

  function start(chosen: BudgetSplitTemplate, chosenParts: BudgetSplitPartDTO[]) {
    setTemplate(chosen);
    setParts(chosenParts.map(toPart));
    setStep("parts");
  }

  const load = useCallback(() => api.getBudgetSplit().then((loaded) => {
    setLoadError(false);
    setView(loaded);
    return loaded;
  }), [api]);

  /** Primeira carga: a divisão salva abre direto nos percentuais. */
  const open = useCallback(() => {
    load()
      .then((loaded) => {
        if (loaded.split) start(loaded.split.template, loaded.split.parts);
      })
      .catch(() => setLoadError(true));
    // `start` só usa setters e o contador de chaves.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [load]);

  useEffect(() => open(), [open]);

  const available = view?.available?.amount ?? "0.00";
  const total = totalPercentage(parts.map((part) => ({ percentage: percent(part) })));
  const shares = parts.map((part) => partAmount(available, percent(part)));
  const allocated = sumBRL(shares);
  const partsReady = parts.length > 0 && total <= 100
    && parts.every((part) => part.name.trim() !== "" && percent(part) >= 1);

  const rowsTotal = sumBRL(rows.map((row) => plain(row.amount)));
  const overAvailable = subtractBRL(rowsTotal, available) ?? "0.00";
  const exceeds = !overAvailable.startsWith("-") && overAvailable !== "0.00";
  const rowsReady = rows.every((row) => row.name.trim() !== "" && plain(row.amount) !== "0.00");

  const changePart = (key: number, change: Partial<Part>) =>
    setParts((current) => current.map((part) => (part.key === key ? { ...part, ...change } : part)));
  const changeRow = (key: number, change: Partial<Row>) =>
    setRows((current) => current.map((row) => (row.key === key ? { ...row, ...change } : row)));

  function review() {
    setError(null);
    setRows(parts.map((part, index) => ({
      key: newKey(), part: part.key, name: part.name, purpose: part.purpose, amount: mask(shares[index]),
    })));
    setStep("review");
  }

  const addRow = (part: Part) =>
    setRows((current) => [...current, { key: newKey(), part: part.key, name: "", purpose: part.purpose, amount: "" }]);

  async function confirm() {
    setBusy(true);
    setError(null);
    try {
      await api.confirmBudgetSplit({
        template,
        parts: parts.map((part) => ({
          name: part.name.trim(),
          purpose: part.purpose,
          wealthAllocation: part.wealthAllocation,
          percentage: percent(part),
        })),
        // Na ordem das partes, mesmo com verbas acrescentadas depois.
        envelopes: parts.flatMap((part) => rows.filter((row) => row.part === part.key).map((row) => ({
          name: row.name.trim(),
          purpose: row.purpose,
          wealthAllocation: part.wealthAllocation,
          amount: { amount: plain(row.amount), currency: "BRL" as const },
        }))),
        expectedAvailable: { amount: available, currency: "BRL" },
      });
      router.push("/verbas");
    } catch (failure) {
      setBusy(false);
      if (failure instanceof ApiError && failure.code === "BUDGET_SPLIT_STALE") {
        setStep("parts");
        setError("O disponível mudou. Os percentuais foram mantidos; revise as verbas antes de criar.");
        load().catch(() => setLoadError(true));
        return;
      }
      setError(failure instanceof ApiError && failure.detail ? failure.detail : "Não foi possível criar as verbas");
    }
  }

  const cancel = () => router.push("/verbas");

  function content() {
    if (loadError) {
      return (
        <Notice tone="danger">
          Não foi possível carregar a divisão de renda.{" "}
          <Button variant="text" onClick={open}>Tentar novamente</Button>
        </Notice>
      );
    }
    if (!view) return <p role="status">Carregando…</p>;
    if (!view.income) {
      return (
        <div className={styles.card}>
          <p>Cadastre sua renda para dividi-la.</p>
          <IncomeForm onSuccess={open} onCancel={cancel} />
        </div>
      );
    }
    if (available === "0.00") {
      return (
        <div className={styles.card}>
          <p>Não há renda livre para dividir: sua renda já está comprometida com as verbas atuais.</p>
          <div className={styles.actions}>
            <Button variant="secondary" onClick={cancel}>Voltar para Verbas</Button>
          </div>
        </div>
      );
    }
    return (
      <>
        <p className={styles.available}>Disponível para dividir: <strong>{formatBRL(available)}</strong></p>
        {step === "model" && modelStep()}
        {step === "parts" && partsStep()}
        {step === "review" && reviewStep()}
      </>
    );
  }

  function modelStep() {
    return (
      <section aria-labelledby="split-model-title" className={styles.card}>
        <h2 id="split-model-title">Escolha um ponto de partida</h2>
        <div className={styles.models}>
          {(Object.keys(BUDGET_SPLIT_TEMPLATES) as BudgetSplitTemplate[]).map((key) => (
            <Button key={key} variant="secondary" onClick={() => start(key, BUDGET_SPLIT_TEMPLATES[key].parts)}>
              {BUDGET_SPLIT_TEMPLATES[key].label}
            </Button>
          ))}
        </div>
        <div className={styles.actions}>
          <Button variant="text" onClick={cancel}>Cancelar</Button>
        </div>
      </section>
    );
  }

  function partsStep() {
    return (
      <section aria-labelledby="split-parts-title" className={styles.card}>
        <h2 id="split-parts-title">Ajuste os percentuais</h2>
        {parts.map((part, index) => {
          const n = index + 1;
          return (
            <fieldset key={part.key} className={styles.group}>
              <legend>Parte {n}</legend>
              <div className={styles.fields}>
                <Field id={`part-name-${part.key}`} label={`Nome da parte ${n}`}>
                  <input value={part.name} maxLength={80} onChange={(e) => changePart(part.key, { name: e.target.value })} />
                </Field>
                <Field id={`part-purpose-${part.key}`} label={`Tipo da parte ${n}`}>
                  <select value={part.purpose}
                    onChange={(e) => changePart(part.key, { purpose: e.target.value as BudgetSplitPurpose })}>
                    {PURPOSES.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                  </select>
                </Field>
                <Field id={`part-percentage-${part.key}`} label={`Percentual da parte ${n}`}>
                  <input inputMode="numeric" value={part.percentage}
                    onChange={(e) => changePart(part.key, { percentage: e.target.value.replace(/\D/g, "").slice(0, 3) })} />
                </Field>
              </div>
              <label className={styles.check}>
                <input type="checkbox" checked={part.wealthAllocation} aria-label={`Alocação de patrimônio da parte ${n}`}
                  onChange={(e) => changePart(part.key, { wealthAllocation: e.target.checked })} />
                Alocação de patrimônio
              </label>
              <div className={styles.partFooter}>
                <strong>{formatBRL(shares[index])}</strong>
                <Button variant="text" aria-label={`Remover parte ${n}`}
                  onClick={() => setParts((current) => current.filter((item) => item.key !== part.key))}>
                  Remover
                </Button>
              </div>
            </fieldset>
          );
        })}
        <Button variant="secondary" onClick={() => setParts((current) => [...current, toPart(BUDGET_SPLIT_TEMPLATES.CUSTOM.parts[0])])}>
          Incluir parte
        </Button>
        <div className={styles.summary} aria-live="polite">
          <p>Total alocado: {formatBRL(allocated)} ({total}%)</p>
          {total > 100
            ? <p className={styles.over}>{total - 100}% a mais: reduza os percentuais para continuar.</p>
            : (
              <>
                {total < 100 && <p>{100 - total}% não alocados</p>}
                <p>Não alocado: {formatBRL(subtractBRL(available, allocated) ?? "0.00")}</p>
              </>
            )}
        </div>
        <div className={styles.actions}>
          <Button variant="text" onClick={cancel}>Cancelar</Button>
          <Button variant="secondary" onClick={() => { setError(null); setStep("model"); }}>Voltar</Button>
          <Button onClick={review} disabled={!partsReady}>Revisar verbas</Button>
        </div>
      </section>
    );
  }

  function reviewStep() {
    return (
      <section aria-labelledby="split-review-title" className={styles.card}>
        <h2 id="split-review-title">Revise as verbas</h2>
        <p>Nada é criado antes de você confirmar.</p>
        {parts.map((part, index) => {
          const own = rows.filter((row) => row.part === part.key);
          const free = subtractBRL(shares[index], sumBRL(own.map((row) => plain(row.amount)))) ?? "0.00";
          return (
            <fieldset key={part.key} className={styles.group}>
              <legend>Verbas de {part.name}</legend>
              {own.map((row, position) => (
                <div key={row.key} className={styles.fields}>
                  <Field id={`row-name-${row.key}`} label="Nome da verba">
                    <input value={row.name} maxLength={80} onChange={(e) => changeRow(row.key, { name: e.target.value })} />
                  </Field>
                  <Field id={`row-purpose-${row.key}`} label="Tipo da verba">
                    <select value={row.purpose}
                      onChange={(e) => changeRow(row.key, { purpose: e.target.value as BudgetSplitPurpose })}>
                      {PURPOSES.map(([value, label]) => <option key={value} value={value}>{label}</option>)}
                    </select>
                  </Field>
                  <Field id={`row-amount-${row.key}`} label="Valor da verba (BRL)">
                    <input inputMode="decimal" value={row.amount}
                      onChange={(e) => changeRow(row.key, { amount: formatBRLInputMask(e.target.value) })} />
                  </Field>
                  {own.length > 1 && (
                    <Button variant="text" aria-label={`Remover verba ${position + 1} de ${part.name}`}
                      onClick={() => setRows((current) => current.filter((item) => item.key !== row.key))}>
                      Remover
                    </Button>
                  )}
                </div>
              ))}
              <div className={styles.partFooter}>
                <span>
                  {free.startsWith("-")
                    ? `${formatBRL(free.slice(1))} acima do valor desta parte`
                    : `${formatBRL(free)} livres nesta parte`}
                </span>
                <Button variant="secondary" onClick={() => addRow(part)}>Adicionar verba</Button>
              </div>
            </fieldset>
          );
        })}
        <div className={styles.summary} aria-live="polite">
          <p>Total das verbas: {formatBRL(rowsTotal)}</p>
          {exceeds && <p className={styles.over}>{formatBRL(overAvailable)} acima do disponível</p>}
          {!rowsReady && <p>Dê um nome e um valor maior que zero a cada verba.</p>}
        </div>
        <div className={styles.actions}>
          <Button variant="text" onClick={cancel} disabled={busy}>Cancelar</Button>
          <Button variant="secondary" onClick={() => { setError(null); setStep("parts"); }} disabled={busy}>Voltar</Button>
          <Button onClick={() => void confirm()} busy={busy} disabled={exceeds || !rowsReady}>Criar verbas</Button>
        </div>
      </section>
    );
  }

  return (
    <AppShell current="envelopes" email={email} onLogout={onLogout}>
      <PageHeader
        eyebrow="Verbas"
        title="Dividir minha renda"
        description="Os modelos são pontos de partida educativos, não recomendação financeira. Ajuste à sua realidade."
      />
      {error && <Notice tone="warning">{error}</Notice>}
      {content()}
    </AppShell>
  );
}
