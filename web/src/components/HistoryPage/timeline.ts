import type { CurrencyCode, EnvelopePurpose, HistoryItemDTO, TimelineItemDTO, TimelineItemType, TimelineTotalsDTO } from "../../lib/api";
import { addDays, formatDateLabel } from "../../lib/dates";
import { formatBRL, formatMoney } from "../../lib/money";

type Tone = "neutral" | "income" | "expense" | "danger";

// icon é decorativo: o tipo é sempre identificado pelo rótulo textual.
export const TYPE_META: Record<TimelineItemType, { label: string; icon: string; tone: Tone; sign: 1 | -1 | 0 }> = {
  EXPENSE: { label: "Gasto", icon: "↓", tone: "expense", sign: -1 },
  INCOME: { label: "Renda extra", icon: "↑", tone: "income", sign: 1 },
  RECURRING_CONFIRMED: { label: "Recorrência confirmada", icon: "↻", tone: "expense", sign: -1 },
  EXPENSE_EDITED: { label: "Gasto editado", icon: "✎", tone: "neutral", sign: 0 },
  EXPENSE_DELETED: { label: "Gasto excluído", icon: "✕", tone: "danger", sign: 0 },
  MONTH_CLOSING: { label: "Mês fechado", icon: "▣", tone: "neutral", sign: 0 },
};

export function groupByDay(items: TimelineItemDTO[]): [string, TimelineItemDTO[]][] {
  const map = new Map<string, TimelineItemDTO[]>();
  for (const item of items) map.set(item.occurredAt, [...(map.get(item.occurredAt) ?? []), item]);
  return Array.from(map.entries());
}

export function signedBRL(plain: string, sign: 1 | -1, currency: CurrencyCode = "BRL"): string {
  return `${sign === 1 ? "+" : "−"} ${formatMoney(plain, currency)}`;
}

// Saldo pode ser negativo: o sinal "−" vem no texto, não só na cor.
export function balanceBRL(plain: string): string {
  return plain.startsWith("-") ? `−${formatBRL(plain.slice(1))}` : formatBRL(plain);
}

export function totalsLabel(t: TimelineTotalsDTO): string {
  const foreign = (t.foreignExpenses ?? []).map((m) => `, Saídas em ${m.currency} ${formatMoney(m.amount, m.currency)}`).join("");
  return `Entradas ${formatBRL(t.income.amount)}, Saídas ${formatBRL(t.expenses.amount)}, Saldo ${balanceBRL(t.balance.amount)}${foreign}`;
}

function toCents(plain: string): bigint {
  return BigInt(plain.replace(".", ""));
}

/** Um total por moeda, sem somar moedas: reais primeiro, depois as outras em ordem de código. */
export function dayTotal(items: TimelineItemDTO[]): string {
  const totals = new Map<CurrencyCode, bigint>();
  for (const { type, amount } of items) {
    const { sign } = TYPE_META[type];
    if (sign === 0 || !amount) continue;
    totals.set(amount.currency, (totals.get(amount.currency) ?? BigInt(0)) + BigInt(sign) * toCents(amount.amount));
  }
  if (totals.size === 0) return "—";
  return [...totals]
    .sort(([a], [b]) => (a === "BRL" ? -1 : b === "BRL" ? 1 : a.localeCompare(b)))
    .map(([currency, total]) => {
      const digits = (total < BigInt(0) ? -total : total).toString().padStart(3, "0");
      return signedBRL(`${digits.slice(0, -2)}.${digits.slice(-2)}`, total < BigInt(0) ? -1 : 1, currency);
    })
    .join(" · ");
}

export function dayHeading(day: string, today: string): string {
  if (day === today) return `Hoje · ${formatDateLabel(day)}`;
  if (day === addDays(today, -1)) return `Ontem · ${formatDateLabel(day)}`;
  return formatDateLabel(day);
}

const TYPE_ORDER = Object.keys(TYPE_META) as TimelineItemType[];

// Ordem canônica mantém a URL estável; desconhecidos e duplicatas somem.
export function parseTypes(raw: string | null): TimelineItemType[] {
  const wanted = new Set((raw ?? "").split(","));
  return TYPE_ORDER.filter((t) => wanted.has(t));
}

// Devolve o valor de `types` para a URL, ou undefined quando nenhum tipo resta.
export function toggleType(current: TimelineItemType[], type: TimelineItemType): string | undefined {
  const next = current.includes(type) ? current.filter((t) => t !== type) : [...current, type];
  return next.length ? TYPE_ORDER.filter((t) => next.includes(t)).join(",") : undefined;
}

export function countLabel(n: number): string {
  if (n === 0) return "Nenhum evento encontrado";
  return n === 1 ? "1 evento" : `${n} eventos`;
}

const DISCLOSURE_TYPES: TimelineItemType[] = ["EXPENSE", "RECURRING_CONFIRMED", "EXPENSE_EDITED"];

export function hasDisclosure(type: TimelineItemType): boolean {
  return DISCLOSURE_TYPES.includes(type);
}

export function monthOf(occurredAt: string): string {
  return occurredAt.slice(0, 7);
}

type EnvelopeInfo = { id: string; name: string; purpose: EnvelopePurpose; role: "OWNER" | "PARTICIPANT" };

// Monta o item dos diálogos da página sem buscar no backend. No EXPENSE o próprio id do evento é o do lançamento
// (a API só preenche entryId em eventos derivados); sem verba, valor ou lançamento não há item.
export function toHistoryItem(item: TimelineItemDTO, envelope: EnvelopeInfo | null | undefined): HistoryItemDTO | null {
  const entryId = item.entryId ?? (item.type === "EXPENSE" ? item.id : null);
  if (!envelope || !entryId || !item.amount) return null;
  return {
    entry: {
      id: entryId,
      envelopeId: envelope.id,
      kind: "EXPENSE",
      amount: item.amount,
      occurredAt: item.occurredAt,
      description: item.description,
      authorId: item.authorId ?? "",
      createdAt: item.createdAt,
    },
    envelopeName: envelope.name,
    purpose: envelope.purpose,
    role: envelope.role,
  };
}
