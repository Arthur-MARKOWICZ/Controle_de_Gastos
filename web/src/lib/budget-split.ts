import type { BudgetSplitPartDTO, BudgetSplitTemplate } from "./api";
import { fromCents, toCents } from "./money";

/** Pontos de partida da divisão de renda (ADR-0057). */
export const BUDGET_SPLIT_TEMPLATES: Record<BudgetSplitTemplate, { label: string; parts: BudgetSplitPartDTO[] }> = {
  SIXTY_TWENTY: {
    label: "60/20/10/10",
    parts: [
      { name: "Gastos fixos", purpose: "FIXED", wealthAllocation: false, percentage: 60 },
      { name: "Investimento", purpose: "GOAL", wealthAllocation: true, percentage: 20 },
      { name: "Reserva de emergência", purpose: "GOAL", wealthAllocation: false, percentage: 10 },
      { name: "Lazer", purpose: "LIMIT", wealthAllocation: false, percentage: 10 },
    ],
  },
  FIFTY_THIRTY_TWENTY: {
    label: "50/30/20",
    parts: [
      { name: "Necessidades", purpose: "FIXED", wealthAllocation: false, percentage: 50 },
      { name: "Desejos", purpose: "LIMIT", wealthAllocation: false, percentage: 30 },
      { name: "Poupança e investimentos", purpose: "GOAL", wealthAllocation: true, percentage: 20 },
    ],
  },
  CUSTOM: {
    label: "Montar do zero",
    parts: [{ name: "", purpose: "LIMIT", wealthAllocation: false, percentage: 0 }],
  },
};

const cents = (plain: string) => toCents(plain) ?? BigInt(0);

/** Disponível × percentual, arredondado para baixo no centavo, sem ponto flutuante. */
export function partAmount(available: string, percentage: number): string {
  return fromCents((cents(available) * BigInt(percentage)) / BigInt(100));
}

export function sumBRL(amounts: string[]): string {
  return fromCents(amounts.reduce((total, amount) => total + cents(amount), BigInt(0)));
}

export function totalPercentage(parts: { percentage: number }[]): number {
  return parts.reduce((total, part) => total + part.percentage, 0);
}
