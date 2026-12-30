/**
 * DTOs de `/api/v1` consumidos pelo desktop.
 *
 * Dinheiro é sempre string decimal com duas casas, como a API devolve. O
 * cliente não converte para número para calcular nada que o usuário veja como
 * saldo — a API é a fonte (ADR-006, ADR-0029).
 */

export type MoneyDTO = { amount: string; currency: string };

export type EnvelopePurpose =
  | "LIMIT"
  | "GOAL"
  | "FIXED"
  | "SAVINGS_TARGET"
  | "ANNUAL_EXPENSE"
  | "TRAVEL";

/** Dados da viagem, na moeda dela; para dependente os valores são nulos (ADR-0056). */
export type TravelDTO = {
  plannedAmount: MoneyDTO | null;
  spentAmount: MoneyDTO | null;
  remainingAmount: MoneyDTO | null;
  exceededAmount: MoneyDTO | null;
  startDate: string | null;
  endDate: string | null;
};

export type EnvelopeRole = "OWNER" | "PARTICIPANT";

/**
 * Verba como vem no campo `envelopes` de `GET /api/v1/ledger/summary`.
 *
 * É daqui que sai o saldo, não de `GET /api/v1/envelopes`: naquele contrato
 * `available` espelha `baseAmount` e `isNegative` é sempre `false`.
 */
export type SummaryEnvelope = {
  id: string;
  name: string;
  purpose: EnvelopePurpose;
  baseAmount: MoneyDTO;
  available: MoneyDTO;
  isNegative: boolean;
  role: EnvelopeRole;
  wealthAllocation: boolean;
  archivedAt: string | null;
  /** Moeda de todos os valores da verba; ausente equivale a BRL. */
  currency?: string;
  /** Só em viagem. */
  travel?: TravelDTO | null;
};

export type IncomeDTO = {
  amount: string;
  currency: string;
  effectiveFrom: string;
};

export type LedgerSummary = {
  /** `null` quando o titular não configurou renda no mês. */
  income: IncomeDTO | null;
  allocated: MoneyDTO;
  unallocated: MoneyDTO;
  envelopes: SummaryEnvelope[];
};

export type ExpenseSuggestionItem = {
  envelopeId: string;
  name: string;
  suggestedAmount: MoneyDTO | null;
};

export type ExpenseSuggestions = {
  asOf: string;
  items: ExpenseSuggestionItem[];
};

/** Preferências de notificação (ADR-0033); horário `HH:mm` em Brasília. */
export type NotificationPreferences = {
  dailyReminder: boolean;
  negativeBalance: boolean;
  sharedExpense: boolean;
  priceIncrease: boolean;
  billDue: boolean;
  reminderTime: string;
};

/** Assinaturas e contas do mês (ADR-0043). */
export type Subscription = {
  id: string;
  envelopeId: string;
  envelopeName: string;
  description: string | null;
  amount: MoneyDTO;
  dayOfMonth: number;
  active: boolean;
  nextDueDate: string | null;
  priceIncrease: { previousAmount: MoneyDTO; newAmount: MoneyDTO } | null;
};
export type SubscriptionList = { monthlyTotal: MoneyDTO; items: Subscription[] };
export type SubscriptionSuggestion = {
  envelopeId: string;
  envelopeName: string;
  description: string;
  amount: MoneyDTO;
  dayOfMonth: number;
};
export type Bill = {
  date: string;
  title: string;
  envelopeId: string;
  envelopeName: string;
  amount: MoneyDTO;
  status: "PAID" | "PENDING" | "SKIPPED" | "SCHEDULED";
};

export type Alert = {
  id: string;
  type: string;
  /** Nulos nos avisos do negócio. */
  envelopeId: string | null;
  envelopeName: string | null;
  /** Nulo nos avisos do negócio. */
  envelopePurpose?: string | null;
  referenceMonth: string;
};

/** Projeção de ritmo LIMIT (`GET /api/v1/reports/limit-spending-pace`). */
export type LimitSpendingPaceRowDTO = {
  envelopeId: string;
  name: string;
  capacity: string;
  spent: string;
  projectedMonthSpend: string;
  dailyRemainingAllowance: string;
  projectedOverrunDay: string | null;
  month: string;
};

export const PURPOSE_LABELS: Record<EnvelopePurpose, string> = {
  LIMIT: "Limite de gasto",
  GOAL: "Meta de aporte",
  FIXED: "Compromisso fixo",
  SAVINGS_TARGET: "Reserva",
  ANNUAL_EXPENSE: "Gasto anual",
  TRAVEL: "Viagem",
};

/** Natureza em que o usuário registra gasto neste corte. */
export function isSpendable(envelope: SummaryEnvelope): boolean {
  return envelope.archivedAt === null;
}

export type LedgerKind = "EXPENSE" | "CONTRIBUTION";

/** Pendência de recorrência; não afeta o saldo antes da confirmação (ADR-0031). */
export type PendingOccurrence = {
  id: string;
  recurringEntryId: string;
  envelopeId: string;
  envelopeName: string;
  kind: LedgerKind;
  description: string | null;
  suggestedAmount: MoneyDTO;
  dueDate: string;
  competence: string;
};

export type PendingOccurrences = { current: PendingOccurrence[]; overdue: PendingOccurrence[] };

export type RecurringEntry = {
  id: string;
  envelopeId: string;
  kind: LedgerKind;
  amount: MoneyDTO;
  dayOfMonth: number;
  description: string | null;
  active: boolean;
  firstCompetence: string;
  version: number;
};

export type RecurringEntryInput = {
  kind: LedgerKind;
  /** String decimal com duas casas, já validada. */
  amount: string;
  dayOfMonth: number;
  description: string | null;
};

export type ExtraIncome = {
  id: string;
  amount: string;
  currency: string;
  description: string;
  date: string;
  competence: string;
};

export type ExtraIncomeList = { entries: ExtraIncome[]; total: string; currency: string };
