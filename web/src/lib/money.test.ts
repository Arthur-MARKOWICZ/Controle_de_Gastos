import { describe, expect, it } from "vitest";
import type { CurrencyCode } from "./api";
import { formatMoney, subtractBRL } from "./money";
import { CURRENCY_NAMES } from "./travel";

describe("subtractBRL", () => {
  it("subtrai o gasto do saldo disponível", () => {
    expect(subtractBRL("240.00", "50.00")).toBe("190.00");
  });

  it("zera o saldo quando o gasto é igual ao disponível", () => {
    expect(subtractBRL("240.00", "240.00")).toBe("0.00");
  });

  it("resulta em saldo negativo quando o gasto supera o disponível", () => {
    expect(subtractBRL("240.00", "300.50")).toBe("-60.50");
  });

  it("aprofunda um saldo que já era negativo", () => {
    expect(subtractBRL("-10.00", "5.25")).toBe("-15.25");
  });

  it("recupera um saldo negativo até o positivo", () => {
    expect(subtractBRL("-0.05", "-0.10")).toBe("0.05");
  });

  it("mantém precisão exata além do limite de ponto flutuante", () => {
    expect(subtractBRL("99999999999999999.99", "0.01")).toBe("99999999999999999.98");
  });

  it("rejeita valores fora do formato decimal com duas casas", () => {
    expect(subtractBRL("240", "50.00")).toBeNull();
    expect(subtractBRL("240.00", "")).toBeNull();
  });
});

describe("formatMoney", () => {
  const norm = (text: string) => text.replace(/\s/g, " ");

  it("formata cada valor com o símbolo da moeda recebida", () => {
    expect(norm(formatMoney("1720.00", "BRL"))).toBe("R$ 1.720,00");
    expect(norm(formatMoney("1720.00", "EUR"))).toBe("€ 1.720,00");
    expect(norm(formatMoney("10.00", "GBP"))).toBe("£ 10,00");
  });

  it("mantém os centavos em toda moeda aceita, inclusive COP", () => {
    for (const currency of Object.keys(CURRENCY_NAMES) as CurrencyCode[]) {
      expect(formatMoney("1234.56", currency)).toMatch(/1\.234,56$/);
    }
  });

  it("formata zero e negativo na moeda da verba", () => {
    expect(norm(formatMoney("0.00", "EUR"))).toBe("€ 0,00");
    expect(norm(formatMoney("-220.00", "EUR"))).toBe("-€ 220,00");
  });

  it("não perde centavos em valores acima do limite de ponto flutuante", () => {
    expect(norm(formatMoney("99999999999999999.99", "EUR"))).toBe("€ 99.999.999.999.999.999,99");
  });

  it("devolve o texto recebido quando não é decimal de duas casas", () => {
    expect(formatMoney("10.5", "EUR")).toBe("10.5");
  });
});
