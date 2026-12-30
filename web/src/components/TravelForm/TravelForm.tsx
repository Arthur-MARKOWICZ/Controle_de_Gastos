"use client";

import { useState } from "react";
import { useAuth } from "../../auth/auth-context";
import { ApiError, createApiClient, type CurrencyCode, type EnvelopeDTO } from "../../lib/api";
import { focusField } from "../../lib/form-errors";
import { currencySymbol, formatBRLInputMask, isValidBRL, maskToPlain } from "../../lib/money";
import { CURRENCY_NAMES, currencyOf } from "../../lib/travel";
import { Button } from "../ui/Button";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import styles from "../EnvelopeForm/EnvelopeForm.module.css";

type Props = {
  /** Viagem em edição; ausente cria uma nova. */
  travel?: EnvelopeDTO;
  onSuccess(): void;
  onCancel(): void;
};

type FieldName = "name" | "currency" | "planned" | "end";

const CURRENCY_CODES = ["CURRENCY_LOCKED", "CURRENCY_NOT_SUPPORTED", "CURRENCY_MISMATCH"];

/** Cria ou edita uma viagem; só o nome é obrigatório (ADR-0056). */
export function TravelForm({ travel, onSuccess, onCancel }: Props) {
  const { client } = useAuth();
  const details = travel?.travel;
  const locked = details?.currencyLocked ?? false;
  const [name, setName] = useState(travel?.name ?? "");
  const [currency, setCurrency] = useState<CurrencyCode>(travel ? currencyOf(travel) : "BRL");
  const [planned, setPlanned] = useState(formatBRLInputMask(details?.plannedAmount?.amount ?? ""));
  const [startDate, setStartDate] = useState(details?.startDate ?? "");
  const [endDate, setEndDate] = useState(details?.endDate ?? "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [fieldErrors, setFieldErrors] = useState<Partial<Record<FieldName, string>>>({});

  function failField(field: FieldName, message: string) {
    setFieldErrors({ [field]: message });
    focusField(`travel-${field}`);
  }

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    setError(null);
    setFieldErrors({});
    const amount = maskToPlain(planned);
    if (!name.trim()) { failField("name", "Informe o nome da viagem"); return; }
    if (amount && (!isValidBRL(amount) || amount === "0.00")) {
      failField("planned", "Informe um valor maior que zero ou deixe em branco");
      return;
    }
    if (startDate && endDate && endDate < startDate) {
      failField("end", "O fim não pode ser antes do início");
      return;
    }
    const plannedAmount = amount ? { amount, currency } : null;
    setBusy(true);
    try {
      const api = createApiClient(client);
      if (travel) {
        await api.updateEnvelope(travel.id, {
          version: travel.version,
          name: name.trim(),
          ...(locked ? {} : { currency }),
          plannedAmount,
          startDate: startDate || null,
          endDate: endDate || null,
        });
      } else {
        await api.createEnvelope({
          name: name.trim(),
          purpose: "TRAVEL",
          currency,
          ...(plannedAmount ? { plannedAmount } : {}),
          ...(startDate ? { startDate } : {}),
          ...(endDate ? { endDate } : {}),
        });
      }
      onSuccess();
    } catch (failure) {
      if (failure instanceof ApiError && CURRENCY_CODES.includes(failure.code)) {
        failField("currency", failure.detail);
      } else {
        setError(failure instanceof ApiError && failure.detail
          ? failure.detail
          : "Não foi possível salvar a viagem. Revise os dados e tente de novo.");
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <form onSubmit={submit} className={styles.form}>
      {error && <Notice tone="danger">{error}</Notice>}
      <p className={styles.context}>
        A viagem não usa a renda mensal: planejar ou gastar aqui não muda o seu não alocado.
      </p>
      <Field id="travel-name" label="Nome da viagem" error={fieldErrors.name}>
        <input value={name} onChange={(event) => setName(event.target.value)} maxLength={80} required placeholder="Ex: Bahia" />
      </Field>
      <Field
        id="travel-currency"
        label="Moeda"
        hint={locked
          ? "A moeda não pode mais mudar porque a viagem já teve gasto, mesmo que excluído ou pendente."
          : "Todos os gastos usam esta moeda, sem conversão. Ela não muda depois do primeiro gasto."}
        error={fieldErrors.currency}
      >
        <select value={currency} disabled={locked} onChange={(event) => setCurrency(event.target.value as CurrencyCode)}>
          {Object.entries(CURRENCY_NAMES).map(([code, label]) => (
            <option key={code} value={code}>{label} ({code})</option>
          ))}
        </select>
      </Field>
      <Field
        id="travel-planned"
        label={`Valor planejado (${currencySymbol(currency)}, opcional)`}
        hint="Só uma referência: você pode gastar mais do que o planejado."
        error={fieldErrors.planned}
      >
        <input
          inputMode="decimal"
          value={planned}
          onChange={(event) => setPlanned(formatBRLInputMask(event.target.value))}
          placeholder="0,00"
        />
      </Field>
      <Field id="travel-start" label="Início (opcional)">
        <input type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} />
      </Field>
      <Field id="travel-end" label="Fim (opcional)" error={fieldErrors.end}>
        <input type="date" value={endDate} onChange={(event) => setEndDate(event.target.value)} />
      </Field>
      <div className={styles.actions}>
        <Button variant="secondary" onClick={onCancel} disabled={busy}>Cancelar</Button>
        <Button type="submit" busy={busy}>{busy ? "Salvando…" : travel ? "Salvar" : "Criar viagem"}</Button>
      </div>
    </form>
  );
}
