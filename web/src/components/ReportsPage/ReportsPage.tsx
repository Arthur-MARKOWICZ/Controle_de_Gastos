"use client";

import { FormEvent, useMemo, useState } from "react";
import { useAuth } from "../../auth/auth-context";
import { ApiError, createApiClient, type ReportFormat, type ReportId } from "../../lib/api";
import { currentMonthSaoPaulo } from "../../lib/dates";
import { AppShell } from "../AppShell/AppShell";
import { Button } from "../ui/Button";
import { PageHeader } from "../ui/PageHeader";
import styles from "./ReportsPage.module.css";

type Props = { email: string; onLogout(): void };

const reports: Array<{ id: ReportId; title: string; description: string; monthly: boolean }> = [
  { id: "expenses-by-purpose", title: "Gastos por tipo", description: "Totais por tipo e uma linha para cada verba.", monthly: false },
  { id: "limit-exceeded-months", title: "Limites extrapolados", description: "Meses em que uma verba de limite fechou negativa.", monthly: true },
  { id: "goals-below-target", title: "Metas abaixo do esperado", description: "Metas de aporte com valor realizado abaixo do esperado.", monthly: true },
  { id: "period-summary", title: "Resumo por período", description: "Mês a mês, com comparativo, em até 12 meses.", monthly: true },
  { id: "tax-support", title: "Apoio ao imposto de renda", description: "Rendimentos e investimentos registrados no ano.", monthly: false },
];

const TAX_NOTICE =
  "Este relatório é um apoio à declaração e não substitui os informes de rendimentos do banco, da corretora ou da fonte pagadora. Ele contém apenas o que você registrou no app. As vendas só reduzem as posições, sem apurar ganho nem imposto. Não inclui imposto retido, CNPJ das fontes nem itens excluídos. Ações, FIIs, Fiagros e Tesouro aparecem pelo custo de compra, proventos pelo valor bruto, e os rendimentos de CDB, LCI, LCA e poupança são estimativas.";

const formatsFor = (type: ReportId): ReportFormat[] =>
  type === "period-summary" || type === "tax-support" ? ["xlsx", "pdf"] : ["xlsx", "csv"];

function monthBounds(year: number, month: number) {
  const mm = String(month).padStart(2, "0");
  const lastDay = String(new Date(Date.UTC(year, month, 0)).getUTCDate()).padStart(2, "0");
  return { from: `${year}-${mm}-01`, to: `${year}-${mm}-${lastDay}` };
}

function initialDates() {
  const month = currentMonthSaoPaulo();
  const [year, value] = month.split("-").map(Number);
  return monthBounds(year, value);
}

function isWholeMonthRange(from: string, to: string) {
  if (!from || !to || from > to) return false;
  const [, , day] = from.split("-").map(Number);
  const [endYear, endMonth, endDay] = to.split("-").map(Number);
  return day === 1 && endDay === new Date(Date.UTC(endYear, endMonth, 0)).getUTCDate();
}

export function ReportsPage({ email, onLogout }: Props) {
  const { client } = useAuth();
  const initial = useMemo(() => initialDates(), []);
  const [type, setType] = useState<ReportId>("expenses-by-purpose");
  const [from, setFrom] = useState(initial.from);
  const [to, setTo] = useState(initial.to);
  const [format, setFormat] = useState<ReportFormat>("xlsx");
  const currentYear = Number(currentMonthSaoPaulo().slice(0, 4));
  const [year, setYear] = useState(String(currentYear));
  const [downloading, setDownloading] = useState(false);
  const [feedback, setFeedback] = useState<string | null>(null);

  const selected = reports.find((report) => report.id === type)!;
  const tax = type === "tax-support";
  const invalidRange = !tax && (!from || !to || from > to);
  const partialMonth = selected.monthly && !isWholeMonthRange(from, to);
  const invalidYear = tax && !(Number.isInteger(Number(year)) && Number(year) >= 2000 && Number(year) <= currentYear);
  const canSubmit = !invalidRange && !partialMonth && !invalidYear && !downloading;

  function selectType(next: ReportId) {
    setType(next);
    if (!formatsFor(next).includes(format)) setFormat("xlsx");
  }

  function applyPreset(preset: "this-month" | "last-month" | "quarter" | "year") {
    const [year, month] = currentMonthSaoPaulo().split("-").map(Number);
    if (preset === "this-month") {
      const bounds = monthBounds(year, month);
      setFrom(bounds.from);
      setTo(bounds.to);
      return;
    }
    if (preset === "last-month") {
      const prevYear = month === 1 ? year - 1 : year;
      const prevMonth = month === 1 ? 12 : month - 1;
      const bounds = monthBounds(prevYear, prevMonth);
      setFrom(bounds.from);
      setTo(bounds.to);
      return;
    }
    if (preset === "quarter") {
      const startDate = new Date(Date.UTC(year, month - 3, 1));
      const start = monthBounds(startDate.getUTCFullYear(), startDate.getUTCMonth() + 1);
      const end = monthBounds(year, month);
      setFrom(start.from);
      setTo(end.to);
      return;
    }
    setFrom(`${year}-01-01`);
    setTo(`${year}-12-31`);
  }

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!canSubmit) return;
    setDownloading(true);
    setFeedback(null);
    try {
      const file = await createApiClient(client).downloadReport(
        type,
        tax ? `${year}-01-01` : from,
        tax ? `${year}-12-31` : to,
        format,
      );
      const url = URL.createObjectURL(file.blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = file.filename;
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 0);
      setFeedback("Relatório gerado. O download deve começar em instantes.");
    } catch (error) {
      setFeedback(
        error instanceof ApiError && error.code === "PREMIUM_REQUIRED"
          ? "Este relatório faz parte do plano pago."
          : "Não foi possível gerar o relatório. Revise o período e tente novamente.",
      );
    } finally {
      setDownloading(false);
    }
  }

  return (
    <AppShell current="reports" email={email} onLogout={onLogout}>
      <div className={styles.page}>
        <PageHeader
          eyebrow="Exportação financeira"
          title="Relatórios"
          description="Escolha um período e baixe um arquivo CSV, XLSX ou PDF com o que você pode visualizar."
        />
        <form className={styles.form} onSubmit={submit}>
          {/* 6A — Cards selecionáveis de relatório sincronizados com o controle acessível */}
          <div className={styles.reportCards} role="group" aria-label="Modelos de relatório">
            {reports.map((report) => (
              <button
                key={report.id}
                type="button"
                className={styles.reportCard}
                aria-pressed={type === report.id}
                onClick={() => selectType(report.id)}
              >
                <strong>{report.title}</strong>
                <span>{report.description}</span>
              </button>
            ))}
          </div>

          <label htmlFor="report-type" className={styles.field}>
            Tipo de relatório
            <select id="report-type" value={type} onChange={(event) => selectType(event.target.value as ReportId)}>
              {reports.map((report) => (
                <option value={report.id} key={report.id}>{report.title}</option>
              ))}
            </select>
          </label>

          {tax ? (
            <label htmlFor="report-year" className={styles.field}>
              Ano
              <input id="report-year" type="number" min={2000} max={currentYear} value={year} onChange={(event) => setYear(event.target.value)} required />
            </label>
          ) : (
            <>
              <div className={styles.presets} role="group" aria-label="Atalhos de período">
                <button type="button" className={styles.presetChip} onClick={() => applyPreset("this-month")}>Este mês</button>
                <button type="button" className={styles.presetChip} onClick={() => applyPreset("last-month")}>Mês passado</button>
                <button type="button" className={styles.presetChip} onClick={() => applyPreset("quarter")}>Último trimestre</button>
                <button type="button" className={styles.presetChip} onClick={() => applyPreset("year")}>Este ano</button>
              </div>

              <div className={styles.dates}>
                <label htmlFor="report-from" className={styles.field}>
                  Data inicial
                  <input id="report-from" type="date" value={from} onChange={(event) => setFrom(event.target.value)} required />
                </label>
                <label htmlFor="report-to" className={styles.field}>
                  Data final
                  <input id="report-to" type="date" value={to} onChange={(event) => setTo(event.target.value)} required />
                </label>
              </div>
            </>
          )}

          <label htmlFor="report-format" className={styles.field}>
            Formato
            <select id="report-format" value={format} onChange={(event) => setFormat(event.target.value as ReportFormat)}>
              {formatsFor(type).map((value) => (
                <option value={value} key={value}>{value.toUpperCase()}</option>
              ))}
            </select>
          </label>

          {invalidRange && <p className={styles.error} role="alert">A data inicial deve ser anterior ou igual à data final.</p>}
          {partialMonth && <p className={styles.error} role="alert">Relatórios mensais exigem início no primeiro dia e término no último dia do mês.</p>}

          {invalidYear && <p className={styles.error} role="alert">Informe um ano entre 2000 e {currentYear}.</p>}
          {tax && <p id="report-tax-notice" className={styles.notice}>{TAX_NOTICE}</p>}

          <div className={styles.actions}>
            <Button type="submit" disabled={!canSubmit} busy={downloading} aria-describedby={tax ? "report-tax-notice" : undefined}>
              {downloading ? "Gerando relatório…" : "Gerar relatório"}
            </Button>
          </div>
          {feedback && <p className={styles.feedback} role="status">{feedback}</p>}
        </form>
      </div>
    </AppShell>
  );
}
