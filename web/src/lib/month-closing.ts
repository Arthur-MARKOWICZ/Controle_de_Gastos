import type { MonthClosingSignalKind } from "./api";

/** Rótulos em português para cada sinal do fechamento (além da cor). */
export function monthClosingSignalLabel(kind: MonthClosingSignalKind): string {
  switch (kind) {
    case "UNALLOCATED_INCOME":
      return "Renda não alocada";
    case "LIMIT_UNUSED":
      return "Economia no limite";
    case "GOAL_UNDERFUNDED":
      return "Meta abaixo do plano";
  }
}

/** Tom visual alinhado a DESIGN.md / tokens `--accent`, `--success`, `--danger`. */
export function monthClosingSignalTone(kind: MonthClosingSignalKind): "accent" | "success" | "danger" {
  switch (kind) {
    case "UNALLOCATED_INCOME":
      return "accent";
    case "LIMIT_UNUSED":
      return "success";
    case "GOAL_UNDERFUNDED":
      return "danger";
  }
}

/** Verbas que aceitam CONTRIBUTION no fechamento (OpenAPI). */
export function isMonthClosingContributionPurpose(purpose: string): boolean {
  return purpose === "GOAL" || purpose === "SAVINGS_TARGET" || purpose === "ANNUAL_EXPENSE";
}
