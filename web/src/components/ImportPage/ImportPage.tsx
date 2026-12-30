"use client";

import Link from "next/link";
import { FormEvent, useMemo, useState } from "react";
import { useAuth } from "../../auth/auth-context";
import {
  ApiError,
  createApiClient,
  type EnvelopeDTO,
  type ImportPreviewLineDTO,
  type StatementSource,
} from "../../lib/api";
import { currentMonthSaoPaulo, formatDateLabel } from "../../lib/dates";
import { formatBRL } from "../../lib/money";
import { AppShell } from "../AppShell/AppShell";
import { Button } from "../ui/Button";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import { PageHeader } from "../ui/PageHeader";
import { useToast } from "../ui/ToastProvider";
import { currencyOf } from "../../lib/travel";
import styles from "./ImportPage.module.css";

const STATUS_LABELS: Record<ImportPreviewLineDTO["status"], string> = {
  NEW: "Nova",
  POSSIBLE_DUPLICATE: "Possível duplicata",
  ALREADY_IMPORTED: "Já importada",
  IGNORED: "Ignorada (entrada)",
  REJECTED: "Rejeitada",
};

const selectable = (line: ImportPreviewLineDTO) => line.status === "NEW" || line.status === "POSSIBLE_DUPLICATE";

const errorMessage = (error: unknown) =>
  error instanceof ApiError ? error.message : "Não foi possível concluir. Tente novamente.";

type Row = ImportPreviewLineDTO & { checked: boolean };

export function ImportPage({ email, onLogout }: { email: string; onLogout(): void }) {
  const { client } = useAuth();
  const api = useMemo(() => createApiClient(client), [client]);
  const { showToast } = useToast();
  const [file, setFile] = useState<File | null>(null);
  const [source, setSource] = useState<StatementSource>("STATEMENT");
  const [rows, setRows] = useState<Row[] | null>(null);
  const [envelopes, setEnvelopes] = useState<EnvelopeDTO[]>([]);
  const [created, setCreated] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const selected = (rows ?? []).filter((row) => row.checked);
  const hasOldLine = selected.some((row) => (row.occurredAt ?? "").slice(0, 7) < currentMonthSaoPaulo());

  function reset() {
    setRows(null);
    setCreated(null);
    setError(null);
  }

  async function run(action: () => Promise<void>) {
    setBusy(true);
    setError(null);
    try {
      await action();
    } catch (caught) {
      setError(errorMessage(caught));
    } finally {
      setBusy(false);
    }
  }

  function preview(event: FormEvent) {
    event.preventDefault();
    if (!file) return;
    reset();
    void run(async () => {
      const { lines } = await api.previewStatementImport(file, source);
      // Depois da pré-visualização: ela pode ter acabado de criar "Sem categoria".
      const all = await api.getEnvelopes();
      // O extrato é em reais: viagem em outra moeda não recebe linhas (ADR-0056).
      setEnvelopes(all.filter((envelope) =>
        envelope.role === "OWNER" && !envelope.archivedAt && currencyOf(envelope) === "BRL"));
      setRows(lines.map((line) => ({ ...line, checked: line.status === "NEW" })));
    });
  }

  function update(index: number, change: Partial<Row>) {
    setRows((current) => current && current.map((row, i) => (i === index ? { ...row, ...change } : row)));
  }

  function confirm() {
    void run(async () => {
      const result = await api.confirmStatementImport(
        selected.map(({ fingerprint, occurredAt, amount, description, envelopeId }) => ({
          fingerprint,
          occurredAt: occurredAt!,
          amount: amount!,
          description,
          envelopeId,
        })),
      );
      setRows(null);
      setCreated(result.created);
      showToast({ message: `${result.created} gastos criados`, tone: "success" });
    });
  }

  return (
    <AppShell current="expenses" email={email} onLogout={onLogout}>
      <div className={styles.page}>
        <PageHeader
          eyebrow="Registro financeiro"
          title="Importar extrato"
          description="Envie um arquivo OFX ou CSV (até 512 KB), revise e escolha o que vira gasto. O arquivo não é guardado."
          actions={<Link href="/gastos" className={styles.back}>Voltar</Link>}
        />

        <form className={styles.upload} onSubmit={preview}>
          <Field id="import-file" label="Arquivo">
            <input
              type="file"
              accept=".ofx,.csv"
              onChange={(event) => {
                setFile(event.target.files?.[0] ?? null);
                reset();
              }}
            />
          </Field>
          <Field id="import-source" label="Tipo de arquivo">
            <select value={source} onChange={(event) => { setSource(event.target.value as StatementSource); reset(); }}>
              <option value="STATEMENT">Extrato bancário</option>
              <option value="CARD">Fatura de cartão</option>
            </select>
          </Field>
          <Button type="submit" variant={rows ? "secondary" : "primary"} disabled={!file} busy={busy && !rows}>
            Pré-visualizar
          </Button>
        </form>

        {error && <Notice tone="danger">{error}</Notice>}

        {created !== null && (
          <Notice tone="success">
            {created} gastos criados. <Link href="/gastos" className={styles.inlineLink}>Ver no histórico</Link>
          </Notice>
        )}

        {rows && (
          <section aria-label="Transações do arquivo" className={styles.review}>
            <ul className={styles.list}>
              {rows.map((row, index) => (
                <li key={index} className={styles.row} data-blocked={!selectable(row) || undefined}>
                  <input
                    type="checkbox"
                    className={styles.check}
                    aria-label={`Importar ${row.description}`}
                    aria-describedby={`import-row-${index} import-amount-${index}`}
                    checked={row.checked}
                    disabled={!selectable(row) || busy}
                    onChange={(event) => update(index, { checked: event.target.checked })}
                  />
                  <div className={styles.text} id={`import-row-${index}`}>
                    <strong>{row.description || "Sem descrição"}</strong>
                    <span className={styles.meta}>
                      {row.occurredAt ? formatDateLabel(row.occurredAt) : "Sem data"}
                      {" · "}
                      {STATUS_LABELS[row.status]}
                      {row.reason && `: ${row.reason}`}
                    </span>
                  </div>
                  <span className={styles.amount} id={`import-amount-${index}`}>{row.amount ? formatBRL(row.amount) : "—"}</span>
                  {selectable(row) && (
                    <select
                      className={styles.envelope}
                      aria-label={`Verba de ${row.description}`}
                      aria-describedby={`import-row-${index} import-amount-${index}`}
                      value={row.envelopeId}
                      disabled={busy}
                      onChange={(event) => update(index, { envelopeId: event.target.value })}
                    >
                      {envelopes.map((envelope) => (
                        <option key={envelope.id} value={envelope.id}>{envelope.name}</option>
                      ))}
                    </select>
                  )}
                </li>
              ))}
            </ul>
            {hasOldLine && (
              <Notice tone="warning">
                Há lançamentos de meses anteriores marcados: saldos acumulados de metas e verbas podem mudar.
              </Notice>
            )}
            <Button onClick={confirm} busy={busy} disabled={selected.length === 0}>
              Confirmar {selected.length} {selected.length === 1 ? "gasto" : "gastos"}
            </Button>
          </section>
        )}
      </div>
    </AppShell>
  );
}
