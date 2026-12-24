"use client";

import { useEffect, useState } from "react";
import { ApiError, type ApiClient, type EvolutionMonthDTO } from "../../lib/api";
import { formatBRL } from "../../lib/money";
import { Notice } from "../ui/Notice";
import styles from "./CarteiraPage.module.css";

const classes = [
  ["fixedIncome", "Renda fixa"],
  ["treasury", "Tesouro"],
  ["savings", "Poupança"],
  ["stocks", "Ações"],
  ["fiis", "FIIs"],
  ["fiagros", "Fiagros"],
] as const;

// centavos em inteiro: a soma das classes não passa por ponto flutuante
const total = (month: EvolutionMonthDTO, field: "cost" | "current") => {
  const cents = classes.reduce((sum, [key]) => sum + BigInt(month[key][field].amount.replace(".", "")), BigInt(0));
  const digits = cents.toString().padStart(3, "0");
  return `${digits.slice(0, -2)}.${digits.slice(-2)}`;
};

export function Evolution({ api }: { api: ApiClient }) {
  const [months, setMonths] = useState<EvolutionMonthDTO[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    api
      .getPortfolioEvolution()
      .then(setMonths)
      .catch((err) =>
        setError(
          err instanceof ApiError && err.code === "PREMIUM_REQUIRED"
            ? "A evolução patrimonial não está disponível no seu plano."
            : "Não foi possível carregar a evolução patrimonial.",
        ),
      );
  }, [api]);

  // a região só aparece com a resposta: o carregamento não é anunciado como conteúdo
  if (!months && !error) return <p className={styles.status} role="status">Carregando evolução…</p>;

  const largest = Math.max(1, ...(months ?? []).map((month) => Number(total(month, "current"))));
  return (
    <section className={styles.section} aria-labelledby="carteira-evolucao-heading">
      <div className={styles.sectionHeader}>
        <h2 id="carteira-evolucao-heading">Evolução patrimonial</h2>
        <span className={styles.sectionNote}>
          O histórico começa na implantação deste recurso; meses anteriores não são estimados.
        </span>
      </div>
      {error && <Notice tone="warning">{error}</Notice>}
      {months?.length === 0 && <p className={styles.status}>Ainda não há meses gravados.</p>}
      {months && months.length > 0 && (
        <div className={styles.tableWrap}>
          <table className={styles.lotsTable} aria-label="Valor bruto da carteira por mês">
            <thead>
              <tr>
                <th>Mês</th>
                <th className={styles.numCol}>Custo</th>
                <th className={styles.numCol}>Valor bruto</th>
                {classes.map(([key, label]) => (
                  <th key={key} className={styles.numCol}>
                    {label}
                  </th>
                ))}
                <th aria-hidden="true" />
              </tr>
            </thead>
            <tbody>
              {months.map((month) => (
                <tr key={month.month}>
                  <th scope="row">
                    {month.month.slice(5)}/{month.month.slice(0, 4)}
                    {!month.complete && <span className={styles.badge}>Parcial</span>}
                  </th>
                  <td className={styles.numCol}>{formatBRL(total(month, "cost"))}</td>
                  <td className={styles.numCol}>{formatBRL(total(month, "current"))}</td>
                  {classes.map(([key]) => (
                    <td key={key} className={styles.numCol}>
                      {formatBRL(month[key].current.amount)}
                    </td>
                  ))}
                  <td className={styles.barCell} aria-hidden="true">
                    <span className={styles.bar} style={{ width: `${(Number(total(month, "current")) / largest) * 100}%` }} />
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
