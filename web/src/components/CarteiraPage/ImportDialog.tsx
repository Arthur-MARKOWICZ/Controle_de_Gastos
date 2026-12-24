"use client";

import { type FormEvent, useState } from "react";
import { ApiError, type createApiClient, type StockImportPreviewLineDTO } from "../../lib/api";
import { formatDateLabel } from "../../lib/dates";
import { formatBRL } from "../../lib/money";
import { Button } from "../ui/Button";
import { Dialog } from "../ui/Dialog";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import styles from "./CarteiraPage.module.css";

type Props = {
  api: ReturnType<typeof createApiClient>;
  open: boolean;
  onClose(): void;
  onSaved(message: string): void;
};

type Row = StockImportPreviewLineDTO & { checked: boolean };

const statusLabels: Record<Row["status"], string> = {
  NEW: "Nova",
  DUPLICATE: "Duplicada: já existe um lote igual, marque para cadastrar outro",
  REJECTED: "Rejeitada",
};

const plural = (count: number, one: string, many: string) => `${count} ${count === 1 ? one : many}`;

const errorMessage = (error: unknown) =>
  error instanceof ApiError ? error.message : "Não foi possível concluir. Tente novamente.";

export function ImportDialog({ open, onClose, ...rest }: Props) {
  return (
    <Dialog open={open} onClose={onClose} title="Importar planilha">
      <ImportFlow {...rest} />
    </Dialog>
  );
}

/** Vive só com o diálogo aberto: fechar descarta o arquivo e a prévia. */
function ImportFlow({ api, onSaved }: Pick<Props, "api" | "onSaved">) {
  const [file, setFile] = useState<File | null>(null);
  const [rows, setRows] = useState<Row[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const selected = (rows ?? []).filter((row) => row.checked);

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

  function download() {
    void run(async () => {
      const template = await api.downloadStockImportTemplate();
      const url = URL.createObjectURL(template.blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = template.filename;
      link.click();
      window.setTimeout(() => URL.revokeObjectURL(url), 0);
    });
  }

  function preview(event: FormEvent) {
    event.preventDefault();
    if (!file) return;
    setRows(null);
    void run(async () => {
      const { lines } = await api.previewStockImport(file);
      setRows(lines.map((line) => ({ ...line, checked: line.status === "NEW" })));
    });
  }

  function confirm() {
    // As duplicadas desmarcadas vão só para o casamento: assim a API não toma a linha nova
    // igual por repetida, e nunca as cria.
    const sent = (rows ?? []).filter((row) => row.checked || row.status === "DUPLICATE");
    void run(async () => {
      const result = await api.confirmStockImport(
        sent.map((row) => ({
          ticker: row.ticker,
          quantity: row.quantity,
          unitPrice: row.unitPrice,
          purchaseDate: row.purchaseDate,
          assetType: row.assetType,
          acceptDuplicate: row.checked && row.status === "DUPLICATE",
          ...(row.checked ? {} : { matchOnly: true }),
        })),
      );
      onSaved(
        plural(result.created, "lote criado", "lotes criados") +
          (result.skipped > 0 ? ` e ${plural(result.skipped, "ignorado", "ignorados")} por já existir.` : "."),
      );
    });
  }

  return (
    <div className={styles.form}>
      <ol className={styles.steps}>
        <li>Baixe o modelo.</li>
        <li>
          Opcional: exporte Movimentação e Negociação em investidor.b3.com.br (até 12 meses por arquivo).
        </li>
        <li>Copie só os lotes (ticker, quantidade, preço e data) para o modelo.</li>
        <li>Salve em xlsx e envie o arquivo abaixo.</li>
        <li>Confira a prévia e confirme.</li>
      </ol>
      <p className={styles.meta}>Não pedimos a senha da B3 nem da corretora. O arquivo não é guardado.</p>
      <Button variant="secondary" onClick={download} disabled={busy}>
        Baixar modelo
      </Button>

      <form className={styles.form} onSubmit={preview}>
        <Field id="stock-import-file" label="Arquivo" hint="xlsx de até 512 KB e 500 linhas.">
          <input
            type="file"
            accept=".xlsx"
            disabled={busy}
            onChange={(event) => {
              setFile(event.target.files?.[0] ?? null);
              setRows(null);
              setError(null);
            }}
          />
        </Field>
        <Button type="submit" variant={rows ? "secondary" : "primary"} disabled={!file} busy={busy && !rows}>
          Pré-visualizar
        </Button>
      </form>

      {error && <Notice tone="danger">{error}</Notice>}

      {rows?.length === 0 && <p role="status">Nenhum lote encontrado na planilha.</p>}

      {rows && rows.length > 0 && (
        <section aria-label="Linhas da planilha" className={styles.form}>
          <ul className={styles.importList}>
            {rows.map((row, index) => (
              <li key={row.row} className={styles.importRow}>
                {row.status !== "REJECTED" && (
                  <input
                    type="checkbox"
                    aria-label={`Importar linha ${row.row}: ${row.ticker}`}
                    aria-describedby={`stock-import-row-${row.row}`}
                    checked={row.checked}
                    disabled={busy}
                    onChange={(event) => {
                      const checked = event.target.checked;
                      setRows(rows.map((other, i) => (i === index ? { ...other, checked } : other)));
                    }}
                  />
                )}
                <div id={`stock-import-row-${row.row}`}>
                  <strong>
                    Linha {row.row}
                    {row.status !== "REJECTED" && `: ${row.ticker}${row.assetType === "FII" ? " (FII)" : row.assetType === "FIAGRO" ? " (Fiagro)" : ""}`}
                  </strong>
                  {row.status !== "REJECTED" && (
                    <p>
                      {plural(row.quantity, "unidade", "unidades")} a {formatBRL(row.unitPrice.amount)} em{" "}
                      {formatDateLabel(row.purchaseDate)}
                    </p>
                  )}
                  <p className={styles.meta}>
                    {statusLabels[row.status]}
                    {row.reason && `: ${row.reason}`}
                  </p>
                </div>
              </li>
            ))}
          </ul>
          <Button onClick={confirm} busy={busy} disabled={selected.length === 0}>
            Confirmar {plural(selected.length, "lote", "lotes")}
          </Button>
        </section>
      )}
    </div>
  );
}
