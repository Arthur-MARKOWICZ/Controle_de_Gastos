"use client";

import { type FormEvent, type ReactNode, useEffect, useState } from "react";
import { ApiError, type ApiClient, type IncomeType, type TreasuryBondDTO } from "../../lib/api";
import { formatDateLabel, todaySaoPaulo } from "../../lib/dates";
import { formatBRL, formatBRLInputMask, isValidBRL } from "../../lib/money";
import { Button } from "../ui/Button";
import { Dialog } from "../ui/Dialog";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import { normalizeMoneyInput, parseQuantity } from "./inputs";
import { incomeTypeLabels, treasuryLabel } from "./labels";
import styles from "./CarteiraPage.module.css";

type DialogProps = { api: ApiClient; onClose(): void; onSaved(message: string): void };

/** Formulário em drawer: erros mantêm o que foi digitado. O estado nasce a cada abertura. */
function FormDialog({
  title,
  submitLabel,
  failure,
  onClose,
  onSubmit,
  children,
}: {
  title: string;
  submitLabel: string;
  failure: string;
  onClose(): void;
  /** Devolve a mensagem de validação, ou null depois de salvar. */
  onSubmit(): Promise<string | null>;
  children: ReactNode;
}) {
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError(null);
    try {
      setError(await onSubmit());
    } catch (err) {
      setError(err instanceof ApiError ? err.message : failure);
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open onClose={onClose} title={title}>
      <form className={styles.form} onSubmit={(event) => void submit(event)}>
        {error && <Notice tone="danger">{error}</Notice>}
        {children}
        <div className={styles.formActions}>
          <Button variant="secondary" onClick={onClose} disabled={busy}>
            Cancelar
          </Button>
          <Button type="submit" variant="primary" busy={busy}>
            {submitLabel}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}

export function TreasuryDialog({ api, onClose, onSaved }: DialogProps) {
  const [bonds, setBonds] = useState<TreasuryBondDTO[] | null>(null);
  const [catalogError, setCatalogError] = useState(false);
  const [selected, setSelected] = useState("");
  const [quantity, setQuantity] = useState("");
  const [unitPrice, setUnitPrice] = useState("");
  const [purchaseDate, setPurchaseDate] = useState(todaySaoPaulo);
  const key = (bond: TreasuryBondDTO) => `${bond.type}|${bond.maturityDate}`;

  useEffect(() => {
    api
      .listTreasuryBonds()
      .then(setBonds)
      .catch(() => setCatalogError(true));
  }, [api]);

  return (
    <FormDialog
      title="Cadastrar Tesouro"
      submitLabel="Salvar título"
      failure="Não foi possível cadastrar o título."
      onClose={onClose}
      onSubmit={async () => {
        const bond = bonds?.find((candidate) => key(candidate) === selected);
        const parsed = parseQuantity(quantity);
        const amount = normalizeMoneyInput(unitPrice);
        if (!bond) return "Escolha um título do catálogo.";
        if (!parsed) return "Informe a quantidade com até duas casas (ex.: 0,50).";
        if (!isValidBRL(amount)) return "Informe o preço unitário em reais.";
        await api.registerTreasuryPosition({
          type: bond.type,
          maturityDate: bond.maturityDate,
          quantity: parsed,
          unitPrice: { amount, currency: "BRL" },
          purchaseDate,
        });
        onSaved("Título do Tesouro cadastrado na sua carteira.");
        return null;
      }}
    >
      {catalogError && <Notice tone="danger">Não foi possível carregar o catálogo do Tesouro.</Notice>}
      {bonds?.length === 0 && <Notice tone="warning">O catálogo do Tesouro ainda não está disponível.</Notice>}
      <Field id="treasury-bond" label="Título" hint="Prefixado, Selic e IPCA+ sem juros semestrais.">
        <select value={selected} onChange={(event) => setSelected(event.target.value)} required>
          <option value="">{bonds || catalogError ? "Escolha o título" : "Carregando catálogo…"}</option>
          {bonds?.map((bond) => (
            <option key={key(bond)} value={key(bond)}>
              {treasuryLabel(bond.type, bond.maturityDate)} · {formatBRL(bond.unitPrice.amount)} em{" "}
              {formatDateLabel(bond.priceDate)}
            </option>
          ))}
        </select>
      </Field>
      <Field id="treasury-quantity" label="Quantidade">
        <input type="text" inputMode="decimal" value={quantity} onChange={(e) => setQuantity(e.target.value)} required />
      </Field>
      <Field id="treasury-unit-price" label="Preço unitário pago (BRL)">
        <input
          type="text"
          inputMode="decimal"
          value={unitPrice}
          placeholder="0,00"
          onChange={(e) => setUnitPrice(formatBRLInputMask(e.target.value))}
          required
        />
      </Field>
      <Field id="treasury-purchase-date" label="Data de compra">
        <input type="date" value={purchaseDate} onChange={(e) => setPurchaseDate(e.target.value)} required />
      </Field>
    </FormDialog>
  );
}

export function SavingsDialog({ api, onClose, onSaved }: DialogProps) {
  const [amount, setAmount] = useState("");
  const [depositDate, setDepositDate] = useState(todaySaoPaulo);

  return (
    <FormDialog
      title="Cadastrar poupança"
      submitLabel="Salvar depósito"
      failure="Não foi possível cadastrar o depósito."
      onClose={onClose}
      onSubmit={async () => {
        const value = normalizeMoneyInput(amount);
        if (!isValidBRL(value)) return "Informe o valor em reais (ex.: 1.000,00).";
        await api.registerSavingsDeposit({ amount: { amount: value, currency: "BRL" }, depositDate });
        onSaved("Depósito de poupança cadastrado na sua carteira.");
        return null;
      }}
    >
      <Field id="savings-amount" label="Valor (BRL)">
        <input
          type="text"
          inputMode="decimal"
          value={amount}
          placeholder="0,00"
          onChange={(e) => setAmount(formatBRLInputMask(e.target.value))}
          required
        />
      </Field>
      <Field id="savings-date" label="Data do depósito" hint="A partir de 04/05/2012.">
        <input type="date" value={depositDate} onChange={(e) => setDepositDate(e.target.value)} required />
      </Field>
    </FormDialog>
  );
}

export function IncomeDialog({ api, onClose, onSaved }: DialogProps) {
  const [ticker, setTicker] = useState("");
  const [type, setType] = useState<IncomeType>("DIVIDEND");
  const [paymentDate, setPaymentDate] = useState(todaySaoPaulo);
  const [amount, setAmount] = useState("");

  return (
    <FormDialog
      title="Cadastrar provento"
      submitLabel="Salvar provento"
      failure="Não foi possível cadastrar o provento."
      onClose={onClose}
      onSubmit={async () => {
        const value = normalizeMoneyInput(amount);
        if (!isValidBRL(value)) return "Informe o valor bruto em reais.";
        await api.registerIncome({
          ticker: ticker.trim().toUpperCase(),
          type,
          paymentDate,
          grossAmount: { amount: value, currency: "BRL" },
        });
        onSaved("Provento registrado. Ele não entra no seu orçamento.");
        return null;
      }}
    >
      <Field id="income-ticker" label="Ticker B3" hint="Ex.: ITUB4, MXRF11">
        <input type="text" value={ticker} onChange={(e) => setTicker(e.target.value)} required />
      </Field>
      <Field id="income-type" label="Tipo">
        <select value={type} onChange={(e) => setType(e.target.value as IncomeType)}>
          {Object.entries(incomeTypeLabels).map(([value, label]) => (
            <option key={value} value={value}>
              {label}
            </option>
          ))}
        </select>
      </Field>
      <Field id="income-date" label="Data de pagamento">
        <input type="date" value={paymentDate} onChange={(e) => setPaymentDate(e.target.value)} required />
      </Field>
      <Field id="income-amount" label="Valor bruto (BRL)" hint="Total recebido, antes do imposto.">
        <input
          type="text"
          inputMode="decimal"
          value={amount}
          placeholder="0,00"
          onChange={(e) => setAmount(formatBRLInputMask(e.target.value))}
          required
        />
      </Field>
    </FormDialog>
  );
}
