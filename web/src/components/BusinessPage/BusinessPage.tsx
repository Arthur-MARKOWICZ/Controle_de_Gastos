"use client";

import { useCallback, useEffect, useState } from "react";
import {
  ApiError,
  type ApiClient,
  type BusinessProfileDTO,
  type BusinessRevenueDTO,
  type BusinessSummaryDTO,
  type BusinessType,
  type BudgetMode,
  type DasDTO,
} from "../../lib/api";
import { formatDateLabel, formatMonthLabel, todaySaoPaulo } from "../../lib/dates";
import { formatBRL, formatBRLInputMask, maskToPlain } from "../../lib/money";
import { Button } from "../ui/Button";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import { HiddenModuleNotice } from "../HiddenModuleNotice/HiddenModuleNotice";
import { PageHeader } from "../ui/PageHeader";
import { ProgressBar } from "../ui/ProgressBar";
import base from "../VerbasPage/Verbas.module.css";
import styles from "../SubscriptionsPage/SubscriptionsPage.module.css";
import card from "../BalanceSimulation/BalanceSimulation.module.css";

export type BusinessApi = Pick<
  ApiClient,
  | "getBusinessProfile"
  | "saveBusinessProfile"
  | "deleteBusinessProfile"
  | "listBusinessRevenues"
  | "createBusinessRevenue"
  | "deleteBusinessRevenue"
  | "getBusinessSummary"
  | "listDas"
  | "setDasPaid"
>;

type Data = {
  profile: BusinessProfileDTO | null;
  revenues: BusinessRevenueDTO[];
  summary: BusinessSummaryDTO | null;
  das: DasDTO[];
};

function messageOf(error: unknown): string {
  if (error instanceof ApiError && error.code === "PREMIUM_REQUIRED") return "A área Negócio faz parte do plano premium.";
  if (error instanceof ApiError && error.detail) return error.detail;
  return "Não foi possível concluir. Tente novamente.";
}

export function BusinessPage({ api }: { api: BusinessApi }) {
  const currentYear = Number(todaySaoPaulo().slice(0, 4));
  const [year, setYear] = useState(currentYear);
  const [data, setData] = useState<Data | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    const profile = await api.getBusinessProfile();
    if (!profile) {
      setData({ profile: null, revenues: [], summary: null, das: [] });
      return;
    }
    const [revenues, summary, das] = await Promise.all([
      api.listBusinessRevenues(year),
      api.getBusinessSummary(year),
      profile.type === "MEI" ? api.listDas() : Promise.resolve({ items: [] as DasDTO[] }),
    ]);
    setData({ profile, revenues: revenues.items, summary, das: das.items });
  }, [api, year]);

  useEffect(() => {
    const timer = window.setTimeout(() => void load().catch((failure) => setError(messageOf(failure))), 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  /** Executa a ação e recarrega; devolve se deu certo. */
  async function run(action: () => Promise<unknown>): Promise<boolean> {
    setError(null);
    try {
      await action();
      await load();
      return true;
    } catch (failure) {
      setError(messageOf(failure));
      return false;
    }
  }

  const profile = data?.profile;

  return (
    <>
      <HiddenModuleNotice module="business" />
      <PageHeader eyebrow="Planejamento" title="Negócio" description="Faturamento e orçamento do seu negócio, separados do pessoal.">
        <p>O app organiza seus registros, mas não substitui um contador.</p>
      </PageHeader>
      {error && <Notice tone="danger">{error}</Notice>}
      {!data && !error && <p role="status">Carregando…</p>}

      <div style={{ display: "grid", gap: "1rem" }}>
        {profile && data?.summary && (
          <>
            <Revenue summary={data.summary} year={year} currentYear={currentYear} onYear={setYear} />
            <Revenues api={api} items={data.revenues} run={run} />
          </>
        )}
        {profile?.type === "MEI" && <Das items={data!.das} onToggle={(item) => void run(() => api.setDasPaid(item.competence, !item.paid))} />}
        {data && <ProfileForm key={profile ? "edit" : "new"} api={api} profile={data.profile} run={run} />}
      </div>
    </>
  );
}

function Revenue({ summary, year, currentYear, onYear }: {
  summary: BusinessSummaryDTO;
  year: number;
  currentYear: number;
  onYear(year: number): void;
}) {
  const percent = summary.percent;
  return (
    <section className={base.purposeSection} aria-labelledby="faturamento-titulo">
      <div className={base.sectionHeader}>
        <h2 id="faturamento-titulo">Faturamento de {year}</h2>
      </div>
      <div className={card.body}>
      <Field id="business-year" label="Ano">
        <select value={year} onChange={(event) => onYear(Number(event.target.value))}>
          {[currentYear, currentYear - 1, currentYear - 2].map((option) => (
            <option key={option} value={option}>{option}</option>
          ))}
        </select>
      </Field>
      <p className={styles.total}>
        <span>Recebido no ano</span> <strong>{formatBRL(summary.revenue.amount)}</strong>
      </p>
      {summary.limit && percent != null && summary.remaining && (
        <>
          <ProgressBar value={Math.min(percent, 100)} max={100} label="Uso do limite anual do MEI" />
          <p>
            {percent.toLocaleString("pt-BR", { maximumFractionDigits: 2 })}% do limite de {formatBRL(summary.limit.amount)}.
            Restam {formatBRL(summary.remaining.amount)}.
          </p>
          {percent >= 100 ? (
            <Notice tone="danger">Você atingiu o limite anual do MEI. Procure um contador.</Notice>
          ) : percent >= 80 ? (
            <Notice tone="warning">Você está perto do limite anual do MEI.</Notice>
          ) : null}
          {summary.law && summary.checkedOn && (
            <p>Fonte do limite: {summary.law}, conferida em {formatDateLabel(summary.checkedOn)}.</p>
          )}
        </>
      )}
      </div>
    </section>
  );
}

function Revenues({ api, items, run }: {
  api: BusinessApi;
  items: BusinessRevenueDTO[];
  run(action: () => Promise<unknown>): Promise<boolean>;
}) {
  const [description, setDescription] = useState("");
  const [amount, setAmount] = useState("");
  const [receivedOn, setReceivedOn] = useState(todaySaoPaulo);
  const [busy, setBusy] = useState(false);

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    const saved = await run(() => api.createBusinessRevenue({
      amount: { amount: maskToPlain(amount), currency: "BRL" },
      description: description.trim(),
      receivedOn,
    }));
    if (saved) {
      setDescription("");
      setAmount("");
    }
    setBusy(false);
  }

  return (
    <section className={base.purposeSection} aria-labelledby="receitas-titulo">
      <div className={base.sectionHeader}>
        <h2 id="receitas-titulo">Receitas do negócio</h2>
        <p>Não entram na sua renda pessoal: registre o pró-labore como renda.</p>
      </div>
      <div className={card.body}>
      <form className={base.dialogForm} onSubmit={submit}>
        <Field id="revenue-description" label="Descrição">
          <input value={description} maxLength={120} required onChange={(event) => setDescription(event.target.value)} />
        </Field>
        <Field id="revenue-amount" label="Valor (BRL)">
          <input inputMode="decimal" placeholder="0,00" required value={amount} onChange={(event) => setAmount(formatBRLInputMask(event.target.value))} />
        </Field>
        <Field id="revenue-date" label="Data de recebimento">
          <input type="date" required value={receivedOn} onChange={(event) => setReceivedOn(event.target.value)} />
        </Field>
        <Button type="submit" busy={busy}>Registrar receita</Button>
      </form>
      {items.length === 0 ? (
        <p>Nenhuma receita registrada no ano.</p>
      ) : (
        <ul className={styles.list}>
          {items.map((item) => (
            <li key={item.id} className={styles.row}>
              <span className={styles.text}>
                <strong>{item.description}</strong>
                <span>{formatDateLabel(item.receivedOn)}</span>
              </span>
              <span>{formatBRL(item.amount.amount)}</span>
              <Button variant="text" aria-label={`Remover receita ${item.description}`} onClick={() => void run(() => api.deleteBusinessRevenue(item.id))}>
                Remover
              </Button>
            </li>
          ))}
        </ul>
      )}
      </div>
    </section>
  );
}

function Das({ items, onToggle }: { items: DasDTO[]; onToggle(item: DasDTO): void }) {
  return (
    <section className={base.purposeSection} aria-labelledby="das-titulo">
      <div className={base.sectionHeader}>
        <h2 id="das-titulo">DAS mensal</h2>
        <p>Vence no dia 20 do mês seguinte; sem expediente bancário, no dia útil seguinte. Marcar como pago não cria gasto.</p>
      </div>
      <div className={card.body}>
      <ul className={styles.list}>
        {items.map((item) => (
          <li key={item.competence} className={styles.row}>
            <label>
              <input type="checkbox" checked={item.paid} onChange={() => onToggle(item)} />{" "}
              DAS de {formatMonthLabel(item.competence)} pago
            </label>
            <span>Vence em {formatDateLabel(item.dueDate)}</span>
          </li>
        ))}
      </ul>
      </div>
    </section>
  );
}

function ProfileForm({ api, profile, run }: {
  api: BusinessApi;
  profile: BusinessProfileDTO | null;
  run(action: () => Promise<unknown>): Promise<boolean>;
}) {
  const [type, setType] = useState<BusinessType>(profile?.type ?? "AUTONOMOUS");
  const [openingDate, setOpeningDate] = useState(profile?.openingDate ?? "");
  const [budgetMode, setBudgetMode] = useState<BudgetMode>(profile?.budgetMode ?? "SEPARATE");
  const [confirming, setConfirming] = useState(false);
  const [busy, setBusy] = useState(false);

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    await run(() => api.saveBusinessProfile({ type, openingDate: type === "MEI" ? openingDate : null, budgetMode }));
    setBusy(false);
  }

  return (
    <section className={base.purposeSection} aria-labelledby="perfil-titulo">
      <div className={base.sectionHeader}>
        <h2 id="perfil-titulo">{profile ? "Perfil do negócio" : "Ativar perfil de negócio"}</h2>
      </div>
      <div className={card.body}>
      <form className={base.dialogForm} onSubmit={submit}>
        <Field id="business-type" label="Tipo de negócio">
          <select value={type} onChange={(event) => setType(event.target.value as BusinessType)}>
            <option value="AUTONOMOUS">Autônomo</option>
            <option value="MEI">MEI</option>
          </select>
        </Field>
        {type === "MEI" && (
          <Field id="business-opening" label="Data de abertura">
            <input type="date" required max={todaySaoPaulo()} value={openingDate} onChange={(event) => setOpeningDate(event.target.value)} />
          </Field>
        )}
        <Field id="business-budget" label="Orçamento do negócio" hint="Separado: as verbas do negócio não usam sua renda nem entram nos totais pessoais.">
          <select value={budgetMode} onChange={(event) => setBudgetMode(event.target.value as BudgetMode)}>
            <option value="SEPARATE">Separado do pessoal</option>
            <option value="COMBINED">Junto com o pessoal</option>
          </select>
        </Field>
        <Button type="submit" busy={busy}>{profile ? "Salvar perfil" : "Ativar perfil"}</Button>
        {profile && <Button variant="text" onClick={() => setConfirming(true)}>Desativar perfil</Button>}
      </form>
      <ConfirmDialog
        open={confirming}
        title="Desativar o perfil de negócio?"
        message="Os registros do negócio são mantidos e voltam se você reativar."
        confirmLabel="Desativar"
        onConfirm={() => { setConfirming(false); void run(() => api.deleteBusinessProfile()); }}
        onCancel={() => setConfirming(false)}
      />
      </div>
    </section>
  );
}
