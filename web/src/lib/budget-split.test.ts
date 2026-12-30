import { describe, expect, it } from "vitest";
import { BUDGET_SPLIT_TEMPLATES, partAmount, sumBRL, totalPercentage } from "./budget-split";

describe("partAmount", () => {
  it.each([
    ["5000.00", 60, "3000.00"],
    ["5000.00", 20, "1000.00"],
    ["5000.00", 10, "500.00"],
    ["1000.01", 33, "330.00"],
    ["1000.01", 34, "340.00"],
    ["0.99", 50, "0.49"],
    ["0.01", 99, "0.00"],
    ["0.00", 100, "0.00"],
  ])("%s a %i%% é %s, arredondado para baixo no centavo", (available, percentage, expected) => {
    expect(partAmount(available, percentage)).toBe(expected);
  });

  it("não perde centavos em valores além da precisão do ponto flutuante", () => {
    expect(partAmount("99999999999999999.99", 100)).toBe("99999999999999999.99");
  });
});

describe("sumBRL", () => {
  it("soma em centavos", () => {
    expect(sumBRL(["0.10", "0.20"])).toBe("0.30");
    expect(sumBRL(["330.00", "330.00", "340.00"])).toBe("1000.00");
    expect(sumBRL([])).toBe("0.00");
  });
});

describe("totalPercentage", () => {
  it("soma os percentuais das partes", () => {
    expect(totalPercentage([{ percentage: 60 }, { percentage: 50 }])).toBe(110);
  });
});

describe("BUDGET_SPLIT_TEMPLATES", () => {
  it("define o 60/20/10/10", () => {
    expect(BUDGET_SPLIT_TEMPLATES.SIXTY_TWENTY.label).toBe("60/20/10/10");
    expect(BUDGET_SPLIT_TEMPLATES.SIXTY_TWENTY.parts).toEqual([
      { name: "Gastos fixos", purpose: "FIXED", wealthAllocation: false, percentage: 60 },
      { name: "Investimento", purpose: "GOAL", wealthAllocation: true, percentage: 20 },
      { name: "Reserva de emergência", purpose: "GOAL", wealthAllocation: false, percentage: 10 },
      { name: "Lazer", purpose: "LIMIT", wealthAllocation: false, percentage: 10 },
    ]);
  });

  it("define o 50/30/20", () => {
    expect(BUDGET_SPLIT_TEMPLATES.FIFTY_THIRTY_TWENTY.label).toBe("50/30/20");
    expect(BUDGET_SPLIT_TEMPLATES.FIFTY_THIRTY_TWENTY.parts).toEqual([
      { name: "Necessidades", purpose: "FIXED", wealthAllocation: false, percentage: 50 },
      { name: "Desejos", purpose: "LIMIT", wealthAllocation: false, percentage: 30 },
      { name: "Poupança e investimentos", purpose: "GOAL", wealthAllocation: true, percentage: 20 },
    ]);
  });

  it("Montar do zero abre com uma parte em branco", () => {
    expect(BUDGET_SPLIT_TEMPLATES.CUSTOM.label).toBe("Montar do zero");
    expect(BUDGET_SPLIT_TEMPLATES.CUSTOM.parts).toHaveLength(1);
    expect(BUDGET_SPLIT_TEMPLATES.CUSTOM.parts[0].name).toBe("");
  });
});
