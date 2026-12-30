/**
 * Rotas de `/api/v1` que o primeiro corte do desktop consome.
 *
 * Saldo e lista de verbas saem de `GET /api/v1/ledger/summary` — não de
 * `GET /api/v1/envelopes`, onde `available` espelha `baseAmount` e
 * `isNegative` é sempre `false` por contrato documentado (ADR-0029).
 */

import { apiCall, IpcError, type ApiMethod } from "./ipc";
import type {
  Alert,
  Bill,
  MoneyDTO,
  SubscriptionList,
  SubscriptionSuggestion,
  ExpenseSuggestions,
  ExtraIncome,
  ExtraIncomeList,
  LimitSpendingPaceRowDTO,
  NotificationPreferences,
  LedgerSummary,
  PendingOccurrences,
  RecurringEntry,
  RecurringEntryInput,
} from "./types";

export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
    /** `code` do `problem+json`, quando a tela trata o caso. */
    readonly code?: string,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

function codeFor(body: string): string | undefined {
  try {
    const code = (JSON.parse(body) as { code?: unknown }).code;
    return typeof code === "string" ? code : undefined;
  } catch {
    return undefined;
  }
}

function messageFor(status: number, body: string): string {
  try {
    // `problem+json` da API traz o texto em `detail`; `message` fica por compatibilidade.
    const parsed = JSON.parse(body) as { message?: unknown; detail?: unknown };
    for (const text of [parsed.message, parsed.detail]) {
      if (typeof text === "string" && text.trim() !== "") return text;
    }
  } catch {
    // corpo sem JSON: cai na mensagem por status
  }
  if (status === 403) return "Você não tem acesso a esta verba.";
  if (status === 404) return "Recurso não encontrado.";
  if (status >= 500) return "A API falhou. Tente de novo em instantes.";
  return `A API recusou a operação (HTTP ${status}).`;
}

async function request<T>(
  method: ApiMethod,
  path: string,
  body?: unknown,
): Promise<T> {
  const reply = await apiCall(method, path, body);
  if (reply.status < 200 || reply.status >= 300) {
    throw new ApiError(reply.status, messageFor(reply.status, reply.body), codeFor(reply.body));
  }
  if (!reply.body || reply.body.trim() === "") {
    return null as T;
  }
  return JSON.parse(reply.body) as T;
}

export function getLedgerSummary(month: string): Promise<LedgerSummary> {
  return request<LedgerSummary>(
    "GET",
    `/api/v1/ledger/summary?month=${encodeURIComponent(month)}`,
  );
}

export function getLimitSpendingPace(month: string): Promise<LimitSpendingPaceRowDTO[]> {
  return request<LimitSpendingPaceRowDTO[]>(
    "GET",
    `/api/v1/reports/limit-spending-pace?month=${encodeURIComponent(month)}`,
  );
}

export function getExpenseSuggestions(): Promise<ExpenseSuggestions> {
  return request<ExpenseSuggestions>("GET", "/api/v1/ledger/expense-suggestions");
}

export function listAlerts(): Promise<{ items: Alert[] }> {
  return request<{ items: Alert[] }>("GET", "/api/v1/alerts");
}

export const NOTIFICATION_PREFERENCES_PATH = "/api/v1/notifications/preferences";
export const NOTIFICATIONS_TODAY_PATH = "/api/v1/notifications/today";

export function getNotificationPreferences(): Promise<NotificationPreferences> {
  return request<NotificationPreferences>("GET", NOTIFICATION_PREFERENCES_PATH);
}

export function updateNotificationPreferences(body: NotificationPreferences): Promise<NotificationPreferences> {
  return request<NotificationPreferences>("PUT", NOTIFICATION_PREFERENCES_PATH, body);
}

/** "Lançou hoje?" na data de negócio do backend; sem valores nem verbas. */
export async function hasExpenseToday(): Promise<boolean> {
  return (await request<{ date: string; hasExpense: boolean }>("GET", NOTIFICATIONS_TODAY_PATH)).hasExpense;
}

export function dismissAlert(id: string): Promise<void> {
  return request<void>("POST", `/api/v1/alerts/${encodeURIComponent(id)}/dismiss`);
}

export type RegisterExpenseInput = {
  /** String decimal com duas casas, já validada. */
  amount: string;
  /** Moeda da verba (padrão BRL); a API recusa outra. */
  currency?: string;
  /** `YYYY-MM-DD` no calendário America/Sao_Paulo. */
  occurredAt: string;
  description: string | null;
};

export function registerExpense(
  envelopeId: string,
  input: RegisterExpenseInput,
): Promise<unknown> {
  return request(
    "POST",
    `/api/v1/envelopes/${encodeURIComponent(envelopeId)}/entries`,
    {
      kind: "EXPENSE",
      amount: { amount: input.amount, currency: input.currency ?? "BRL" },
      occurredAt: input.occurredAt,
      description: input.description,
    },
  );
}

export const PENDING_OCCURRENCES_PATH = "/api/v1/recurring-occurrences/pending";

export function listPendingOccurrences(): Promise<PendingOccurrences> {
  return request<PendingOccurrences>("GET", PENDING_OCCURRENCES_PATH);
}

/** Sem ajuste, a API usa o valor sugerido e a data prevista. */
export function confirmOccurrence(
  id: string,
  adjustment?: { amount: string; occurredAt: string },
): Promise<unknown> {
  return request("POST", `/api/v1/recurring-occurrences/${encodeURIComponent(id)}/confirm`,
    adjustment
      ? { amount: { amount: adjustment.amount, currency: "BRL" }, occurredAt: adjustment.occurredAt }
      : {});
}

export function discardOccurrence(id: string): Promise<void> {
  return request<void>("POST", `/api/v1/recurring-occurrences/${encodeURIComponent(id)}/discard`);
}

export function recurringPath(envelopeId: string): string {
  return `/api/v1/envelopes/${encodeURIComponent(envelopeId)}/recurring-entries`;
}

export function listRecurringEntries(envelopeId: string): Promise<RecurringEntry[]> {
  return request<RecurringEntry[]>("GET", recurringPath(envelopeId));
}

export function createRecurringEntry(envelopeId: string, input: RecurringEntryInput): Promise<RecurringEntry> {
  return request<RecurringEntry>("POST", recurringPath(envelopeId), {
    kind: input.kind,
    amount: { amount: input.amount, currency: "BRL" },
    dayOfMonth: input.dayOfMonth,
    description: input.description,
  });
}

export function updateRecurringEntry(
  envelopeId: string,
  id: string,
  input: RecurringEntryInput & { active: boolean },
): Promise<RecurringEntry> {
  return request<RecurringEntry>("PUT", `${recurringPath(envelopeId)}/${encodeURIComponent(id)}`, {
    kind: input.kind,
    amount: { amount: input.amount, currency: "BRL" },
    dayOfMonth: input.dayOfMonth,
    description: input.description,
    active: input.active,
  });
}

/** Exclusão lógica: lançamentos já confirmados permanecem; pendências são descartadas. */
export function deleteRecurringEntry(envelopeId: string, id: string): Promise<void> {
  return request<void>("DELETE", `${recurringPath(envelopeId)}/${encodeURIComponent(id)}`);
}

const EXTRA_INCOME_PATH = "/api/v1/income/extra";

export function listExtraIncome(month: string): Promise<ExtraIncomeList> {
  return request<ExtraIncomeList>("GET", `${EXTRA_INCOME_PATH}?month=${encodeURIComponent(month)}`);
}

export function createExtraIncome(input: { amount: string; description: string; date: string }): Promise<ExtraIncome> {
  return request<ExtraIncome>("POST", EXTRA_INCOME_PATH, input);
}

export function deleteExtraIncome(id: string): Promise<void> {
  return request<void>("DELETE", `${EXTRA_INCOME_PATH}/${encodeURIComponent(id)}`);
}

const SUBSCRIPTIONS_PATH = "/api/v1/subscriptions";

export function getSubscriptions(): Promise<SubscriptionList> {
  return request<SubscriptionList>("GET", SUBSCRIPTIONS_PATH);
}

export function getSubscriptionSuggestions(): Promise<{ items: SubscriptionSuggestion[] }> {
  return request<{ items: SubscriptionSuggestion[] }>("GET", `${SUBSCRIPTIONS_PATH}/suggestions`);
}

export function getBillCalendar(month: string): Promise<{ month: string; items: Bill[] }> {
  return request("GET", `${SUBSCRIPTIONS_PATH}/calendar?month=${encodeURIComponent(month)}`);
}

export function acceptSuggestion(body: {
  envelopeId: string;
  description: string;
  amount: MoneyDTO;
  dayOfMonth: number;
}): Promise<unknown> {
  return request("POST", `${SUBSCRIPTIONS_PATH}/suggestions/accept`, body);
}

export function dismissSuggestion(envelopeId: string, description: string): Promise<void> {
  return request<void>("POST", `${SUBSCRIPTIONS_PATH}/suggestions/dismiss`, { envelopeId, description });
}

export { IpcError };
