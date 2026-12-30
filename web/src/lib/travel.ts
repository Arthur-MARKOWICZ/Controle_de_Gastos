import type { CurrencyCode, EnvelopeDTO } from "./api";
import { formatMoney } from "./money";

/** Moedas aceitas em viagem (ADR-0056), com o Real primeiro por ser o padrão. */
export const CURRENCY_NAMES: Record<CurrencyCode, string> = {
  BRL: "Real brasileiro",
  USD: "Dólar americano",
  EUR: "Euro",
  GBP: "Libra esterlina",
  ARS: "Peso argentino",
  UYU: "Peso uruguaio",
  PEN: "Sol peruano",
  COP: "Peso colombiano",
  MXN: "Peso mexicano",
  BOB: "Boliviano",
  CAD: "Dólar canadense",
  AUD: "Dólar australiano",
  CHF: "Franco suíço",
};

export function currencyOf(envelope: EnvelopeDTO): CurrencyCode {
  return envelope.currency ?? "BRL";
}

/** Moeda da viagem, ou `undefined` em verba de outro tipo. */
export function travelCurrency(envelope: EnvelopeDTO): CurrencyCode | undefined {
  return envelope.purpose === "TRAVEL" ? currencyOf(envelope) : undefined;
}

/** Viagem sem planejado (ou vista por dependente) não tem saldo para mostrar. */
export function hasBalance(envelope: EnvelopeDTO): boolean {
  return envelope.purpose !== "TRAVEL" || Boolean(envelope.travel?.plannedAmount);
}

/** Valor curto da verba nos atalhos de lançamento: saldo ou, na viagem sem planejado, o total gasto. */
export function envelopeFigure(envelope: EnvelopeDTO): string {
  if (hasBalance(envelope)) return formatMoney(envelope.available.amount, currencyOf(envelope));
  const spent = envelope.travel?.spentAmount;
  return spent ? `${formatMoney(spent.amount, spent.currency)} gastos` : currencyOf(envelope);
}

export function archiveMessage(envelope: EnvelopeDTO | null): string {
  if (envelope?.purpose !== "TRAVEL") {
    return "A verba deixa de aparecer nos próximos meses. Os lançamentos já registrados continuam no histórico.";
  }
  const base = "A viagem deixa de aceitar gastos. Os lançamentos já registrados continuam no histórico.";
  return envelope.shared
    ? `${base} Confira o acerto de contas antes: depois de encerrar, ele deixa de estar disponível.`
    : base;
}
