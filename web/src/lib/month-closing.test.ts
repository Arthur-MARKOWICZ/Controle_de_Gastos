import { describe, expect, it } from "vitest";
import {
  isMonthClosingContributionPurpose,
  monthClosingSignalLabel,
  monthClosingSignalTone,
} from "./month-closing";

describe("month-closing labels e tons", () => {
  it("rotula e tonaliza os três kinds com accent, success e danger", () => {
    expect(monthClosingSignalLabel("UNALLOCATED_INCOME")).toBe("Renda não alocada");
    expect(monthClosingSignalTone("UNALLOCATED_INCOME")).toBe("accent");

    expect(monthClosingSignalLabel("LIMIT_UNUSED")).toBe("Economia no limite");
    expect(monthClosingSignalTone("LIMIT_UNUSED")).toBe("success");

    expect(monthClosingSignalLabel("GOAL_UNDERFUNDED")).toBe("Meta abaixo do plano");
    expect(monthClosingSignalTone("GOAL_UNDERFUNDED")).toBe("danger");
  });

  it("aceita só verbas que acumulam como destino de aporte", () => {
    expect(isMonthClosingContributionPurpose("GOAL")).toBe(true);
    expect(isMonthClosingContributionPurpose("SAVINGS_TARGET")).toBe(true);
    expect(isMonthClosingContributionPurpose("ANNUAL_EXPENSE")).toBe(true);
    expect(isMonthClosingContributionPurpose("LIMIT")).toBe(false);
    expect(isMonthClosingContributionPurpose("FIXED")).toBe(false);
  });
});
