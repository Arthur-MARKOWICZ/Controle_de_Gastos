import type { IncomeType, TreasuryType } from "../../lib/api";

const treasuryNames: Record<TreasuryType, string> = {
  PREFIXED: "Tesouro Prefixado",
  SELIC: "Tesouro Selic",
  IPCA: "Tesouro IPCA+",
};

export const treasuryLabel = (type: TreasuryType, maturityDate: string) =>
  `${treasuryNames[type]} ${maturityDate.slice(0, 4)}`;

export const incomeTypeLabels: Record<IncomeType, string> = {
  DIVIDEND: "Dividendo",
  JCP: "JCP",
  FII_INCOME: "Rendimento de FII/Fiagro",
  AMORTIZATION: "Amortização",
};
