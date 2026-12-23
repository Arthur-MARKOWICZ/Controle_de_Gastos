"use client";

import { type FormEvent, useState } from "react";
import { ApiError, type ApiClient, type CdbIndexer, type ComparisonDTO, type ComparisonItemRequest } from "../../lib/api";
import { formatBRL, formatBRLInputMask, isValidBRL } from "../../lib/money";
import { Button } from "../ui/Button";
import { Field } from "../ui/Field";
import { Notice } from "../ui/Notice";
import { normalizeMoneyInput, parseAnnualRatePercentToDecimal, parseCdiPercent } from "./inputs";
import styles from "./CarteiraPage.module.css";

type Item = { key: number; product: ComparisonItemRequest["product"]; indexer: CdbIndexer; rate: string };

const MAX_ITEMS = 6;
const productLabel = (product: string) => (product === "SAVINGS" ? "Poupança" : product);
const newItem = (key: number): Item => ({ key, product: "CDB", indexer: "PREFIXED", rate: "" });

function toRequest({ product, indexer, rate }: Item): ComparisonItemRequest | null {
  if (product === "SAVINGS") return { product };
  if (indexer === "CDI") {
    const cdiPercent = parseCdiPercent(rate);
    return cdiPercent ? { product, indexer, cdiPercent } : null;
  }
  const annualRate = parseAnnualRatePercentToDecimal(rate);
  return annualRate ? { product, indexer, annualRate } : null;
}

export function Comparison({ api }: { api: ApiClient }) {
  const [amount, setAmount] = useState("");
  const [days, setDays] = useState("");
  const [items, setItems] = useState<Item[]>([newItem(0)]);
  const [result, setResult] = useState<ComparisonDTO | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const change = (key: number, patch: Partial<Item>) =>
    setItems((current) => current.map((item) => (item.key === key ? { ...item, ...patch } : item)));

  async function submit(event: FormEvent) {
    event.preventDefault();
    const value = normalizeMoneyInput(amount);
    const term = Number(days);
    const requests = items.map(toRequest);
    setResult(null);
    if (!isValidBRL(value) || !Number.isInteger(term) || term < 1 || term > 3600) {
      setError("Informe o valor em reais e um prazo de 1 a 3600 dias.");
      return;
    }
    if (requests.some((request) => request === null)) {
      setError("Informe a taxa de cada produto.");
      return;
    }
    setBusy(true);
    setError(null);
    try {
      setResult(
        await api.compareProducts({
          amount: { amount: value, currency: "BRL" },
          days: term,
          items: requests as ComparisonItemRequest[],
        }),
      );
    } catch (err) {
      if (err instanceof ApiError && err.code === "PREMIUM_REQUIRED") {
        setError("A comparação não está disponível no seu plano.");
      } else {
        setError(err instanceof ApiError ? err.message : "Não foi possível comparar.");
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className={styles.section} aria-labelledby="carteira-comparar-heading">
      <div className={styles.sectionHeader}>
        <h2 id="carteira-comparar-heading">Comparar produtos</h2>
        <span className={styles.sectionNote}>
          Simulação estimada com a última taxa conhecida mantida constante. Nada é gravado.
        </span>
      </div>
      <form className={`${styles.form} ${styles.card}`} onSubmit={(event) => void submit(event)}>
        {error && <Notice tone="danger">{error}</Notice>}
        <div className={styles.kvGrid}>
          <Field id="comparison-amount" label="Valor a aplicar (BRL)">
            <input
              type="text"
              inputMode="decimal"
              value={amount}
              placeholder="0,00"
              onChange={(e) => setAmount(formatBRLInputMask(e.target.value))}
              required
            />
          </Field>
          <Field id="comparison-days" label="Prazo (dias)">
            <input type="number" min="1" max="3600" value={days} onChange={(e) => setDays(e.target.value)} required />
          </Field>
        </div>
        {items.map((item, index) => {
          const suffix = index === 0 ? "" : ` ${index + 1}`;
          return (
            <div key={item.key} className={styles.kvGrid}>
              <Field id={`comparison-product-${item.key}`} label={`Produto${suffix}`}>
                <select
                  value={item.product}
                  onChange={(e) => change(item.key, { product: e.target.value as Item["product"] })}
                >
                  <option value="CDB">CDB</option>
                  <option value="LCI">LCI</option>
                  <option value="LCA">LCA</option>
                  <option value="SAVINGS">Poupança</option>
                </select>
              </Field>
              {item.product !== "SAVINGS" && (
                <>
                  <Field id={`comparison-indexer-${item.key}`} label={`Indexador${suffix}`}>
                    <select
                      value={item.indexer}
                      onChange={(e) => change(item.key, { indexer: e.target.value as CdbIndexer, rate: "" })}
                    >
                      <option value="PREFIXED">Prefixado</option>
                      <option value="CDI">% do CDI</option>
                    </select>
                  </Field>
                  <Field
                    id={`comparison-rate-${item.key}`}
                    label={`${item.indexer === "CDI" ? "% do CDI" : "Taxa anual (% a.a.)"}${suffix}`}
                  >
                    <input
                      type="text"
                      inputMode="decimal"
                      value={item.rate}
                      onChange={(e) => change(item.key, { rate: e.target.value })}
                      required
                    />
                  </Field>
                </>
              )}
              {items.length > 1 && (
                <Button variant="text" onClick={() => setItems(items.filter((other) => other.key !== item.key))}>
                  Remover produto{suffix}
                </Button>
              )}
            </div>
          );
        })}
        <div className={styles.formActions}>
          {items.length < MAX_ITEMS && (
            <Button variant="secondary" onClick={() => setItems([...items, newItem(items[items.length - 1].key + 1)])}>
              Adicionar produto
            </Button>
          )}
          <Button type="submit" variant="primary" busy={busy}>
            Comparar
          </Button>
        </div>
      </form>
      {result && (
        <ul className={styles.cardList} aria-label="Resultado da simulação">
          {result.items.map((item, index) => (
            <li key={index} className={styles.card}>
              <p className={styles.ticker}>{productLabel(item.product)}</p>
              <dl className={styles.kvGrid}>
                {[
                  ["Bruto estimado", item.grossValue],
                  ["IOF", item.iof],
                  ["IR", item.incomeTax],
                  ["Líquido estimado", item.netValue],
                ].map(([label, money]) => (
                  <div key={label as string} className={styles.kv}>
                    <dt>{label as string}</dt>
                    <dd>{formatBRL((money as { amount: string }).amount)}</dd>
                  </div>
                ))}
              </dl>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
