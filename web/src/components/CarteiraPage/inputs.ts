import { isValidBRL, maskToPlain } from "../../lib/money";

export function normalizeMoneyInput(raw: string): string {
  const trimmed = raw.trim();
  if (isValidBRL(trimmed)) return trimmed;
  const fromMask = maskToPlain(trimmed);
  if (isValidBRL(fromMask)) return fromMask;
  return trimmed.replace(/\./g, "").replace(",", ".");
}

/** Converte taxa percentual anual (ex.: "12,50" -> "0.1250") para o formato decimal da API. */
export function parseAnnualRatePercentToDecimal(raw: string): string | null {
  const cleaned = raw.trim().replace("%", "").replace(",", ".");
  if (!cleaned || !/^\d+(\.\d+)?$/.test(cleaned)) return null;
  const pct = Number(cleaned);
  if (!Number.isFinite(pct) || pct <= 0 || pct > 1000) return null;
  return (pct / 100).toFixed(4);
}

/** Converte o percentual do CDI digitado ("110" ou "110,5") para o formato da API ("110.00"), de 0 a 300. */
export function parseCdiPercent(raw: string): string | null {
  const cleaned = raw.trim().replace("%", "").replace(",", ".");
  if (!/^\d+(\.\d{1,2})?$/.test(cleaned)) return null;
  const pct = Number(cleaned);
  if (!Number.isFinite(pct) || pct <= 0 || pct > 300) return null;
  // toFixed(2) é exato aqui: a entrada tem no máximo 2 casas e não é dinheiro
  return pct.toFixed(2);
}

/** Quantidade de título com até duas casas ("2,5" -> "2.50"), maior que zero. */
export function parseQuantity(raw: string): string | null {
  const match = /^(\d{1,9})(?:[.,](\d{1,2}))?$/.exec(raw.trim());
  if (!match) return null;
  const quantity = `${match[1]}.${(match[2] ?? "").padEnd(2, "0")}`;
  return Number(quantity) > 0 ? quantity : null;
}
