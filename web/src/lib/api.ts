import { AuthClient } from "../auth/auth-client";

/** Lista fechada da API (ADR-0056); só viagem usa moeda diferente de BRL. */
export type CurrencyCode =
  | "BRL" | "USD" | "EUR" | "GBP" | "ARS" | "UYU" | "PEN" | "COP" | "MXN" | "BOB" | "CAD" | "AUD" | "CHF";
export type MoneyDTO = { amount: string; currency: CurrencyCode };
export type EnvelopePurpose = "LIMIT" | "GOAL" | "FIXED" | "SAVINGS_TARGET" | "ANNUAL_EXPENSE" | "TRAVEL";
/** Dados da viagem; para dependente, valores e `currencyLocked` são nulos. */
export type TravelDTO = {
  plannedAmount: MoneyDTO | null;
  spentAmount: MoneyDTO | null;
  remainingAmount: MoneyDTO | null;
  exceededAmount: MoneyDTO | null;
  startDate: string | null;
  endDate: string | null;
  /** A troca de moeda seria recusada: já houve lançamento, mesmo excluído, ou há gasto pendente. */
  currencyLocked?: boolean | null;
};
export type AnnualExpenseDTO = { annualAmount: MoneyDTO; dueMonth: number; dueDay: number; fundingMode: "MONTHLY" | "ONE_TIME" };
export type GoalProgressDTO = { plannedAmount: MoneyDTO; contributedAmount: MoneyDTO; remainingAmount: MoneyDTO; percent: number };

export type EnvelopeContext = "PERSONAL" | "BUSINESS";

/** Perfil de negócio, receitas e DAS (ADR-0049). */
export type BusinessType = "MEI" | "AUTONOMOUS";
export type BudgetMode = "SEPARATE" | "COMBINED";
export type BusinessProfileDTO = { type: BusinessType; openingDate: string | null; budgetMode: BudgetMode };
export type BusinessRevenueDTO = { id: string; amount: MoneyDTO; description: string; receivedOn: string };
export type BusinessRevenueRequest = Omit<BusinessRevenueDTO, "id">;
export type BusinessSummaryDTO = {
  year: number;
  revenue: MoneyDTO;
  limit: MoneyDTO | null;
  percent: number | null;
  remaining: MoneyDTO | null;
  law: string | null;
  checkedOn: string | null;
};
export type DasDTO = { competence: string; dueDate: string; paid: boolean };

export type EnvelopeDTO = {
  id: string;
  ownerId: string;
  name: string;
  purpose: EnvelopePurpose;
  baseAmount: MoneyDTO;
  targetAmount: MoneyDTO | null;
  targetReachedAt: string | null;
  annualExpense?: AnnualExpenseDTO | null;
  goalProgress?: GoalProgressDTO | null;
  available: MoneyDTO;
  isNegative: boolean;
  role: "OWNER" | "PARTICIPANT";
  /** Perfil do participante (nulo para o proprietário); `DEPENDENT` só registra gastos. */
  participantProfile?: "MEMBER" | "DEPENDENT" | null;
  /** Verba com participantes (ou da qual o usuário participa). */
  shared?: boolean;
  /** Gastos aguardando aprovação; só o proprietário vê um valor diferente de zero. */
  pendingApprovalCount?: number;
  wealthAllocation: boolean;
  /** Verba de sistema ("Sem categoria"). */
  system?: boolean;
  createdAt: string;
  archivedAt: string | null;
  version: number;
  /** Verba pessoal ou do negócio (ADR-0049); ausente equivale a pessoal. */
  context?: EnvelopeContext;
  /** Falso para verba do negócio que o dono mantém separada; calculado pela API. */
  countsInPersonalBudget?: boolean;
  /** Prazo da meta de acumulação, calculado pela API; ausente sem prazo. */
  deadline?: SavingsDeadlineDTO | null;
  /** Moeda de todos os valores da verba; ausente equivale a BRL. */
  currency?: CurrencyCode;
  /** Só em viagem. */
  travel?: TravelDTO | null;
};

type TravelFields = {
  currency?: CurrencyCode;
  /** No PATCH, `null` remove o planejado ou a data. */
  plannedAmount?: MoneyDTO | null;
  startDate?: string | null;
  endDate?: string | null;
};

export type SavingsDeadlineDTO = {
  targetMonth: string;
  status: "OPEN" | "REACHED" | "OVERDUE";
  monthsLeft: number;
  monthlyRequired: MoneyDTO | null;
};

export type ProjectionAdjustment = { envelopeId: string; amount: string };
export type ProjectionRequest = { cuts?: ProjectionAdjustment[]; extraContributions?: ProjectionAdjustment[] };
export type ProjectionScenarioDTO = {
  monthlySurplus: string;
  freeAfterContributions: string;
  balance12: string;
  balance24: string;
  goals: {
    envelopeId: string;
    name: string;
    monthlyContribution: string;
    balance12: string;
    balance24: string;
    reachMonth: string | null;
  }[];
};
export type ProjectionDTO = { savedAmount: string; baseline: ProjectionScenarioDTO; scenario: ProjectionScenarioDTO };

export type CreateEnvelopeRequest = TravelFields & {
  name: string;
  purpose: EnvelopePurpose;
  /** Obrigatório, menos em viagem. */
  baseAmount?: MoneyDTO;
  targetAmount?: MoneyDTO;
  /** `YYYY-MM`; no PATCH, `""` remove o prazo. */
  targetMonth?: string;
  annualAmount?: MoneyDTO;
  dueMonth?: number;
  dueDay?: number;
  fundingMode?: "MONTHLY" | "ONE_TIME";
  wealthAllocation?: boolean;
  context?: EnvelopeContext;
};

export type UpdateEnvelopeRequest = TravelFields & {
  version: number;
  context?: EnvelopeContext;
  name?: string;
  baseAmount?: MoneyDTO;
  purpose?: EnvelopePurpose;
  targetAmount?: MoneyDTO;
  /** `YYYY-MM`; no PATCH, `""` remove o prazo. */
  targetMonth?: string;
  annualAmount?: MoneyDTO;
  dueMonth?: number;
  dueDay?: number;
  fundingMode?: "MONTHLY" | "ONE_TIME";
  wealthAllocation?: boolean;
};

export type LedgerEntryDTO = {
  id: string;
  envelopeId: string;
  kind: "EXPENSE" | "CONTRIBUTION";
  amount: MoneyDTO;
  occurredAt: string;
  description: string | null;
  authorId: string;
  createdAt: string;
  deletedAt?: string | null;
  targetJustReached?: boolean;
};

export type HistoryItemDTO = {
  entry: LedgerEntryDTO;
  envelopeName: string;
  purpose: EnvelopePurpose;
  role: "OWNER" | "PARTICIPANT";
};

export type HistoryPageDTO = {
  items: HistoryItemDTO[];
  page: number;
  size: number;
  hasNext: boolean;
  /** Soma em BRL dos gastos ativos que atendem aos filtros, em todas as páginas. */
  matchedTotal: MoneyDTO;
  /** Um subtotal por moeda estrangeira, com os mesmos filtros. */
  foreignTotals?: MoneyDTO[];
};

export type HistoryAuthorFilter = "ME" | "OTHERS";

/** Filtros opcionais do histórico; vazios não são enviados. */
export type HistoryFilters = { q?: string; envelopeId?: string; author?: HistoryAuthorFilter };

export type InAppAlertDTO = {
  id: string;
  type: "NEGATIVE_BALANCE" | "SHARED_EXPENSE" | "EXPENSE_PENDING_APPROVAL" | "PRICE_INCREASE" | "BILL_DUE"
    | "MEI_LIMIT" | "DAS_DUE";
  /** Nulos nos avisos do negócio. */
  envelopeId: string | null;
  envelopeName: string | null;
  /** Nulo nos avisos do negócio. */
  envelopePurpose?: string | null;
  referenceMonth: string;
  createdAt: string;
};

export type AlertListDTO = { items: InAppAlertDTO[] };

/** Consentimento por tipo e horário do lembrete diário (ADR-0033). Horário em `HH:mm`. */
export type NotificationPreferencesDTO = {
  dailyReminder: boolean;
  negativeBalance: boolean;
  sharedExpense: boolean;
  priceIncrease: boolean;
  billDue: boolean;
  meiLimit?: boolean;
  dasDue?: boolean;
  reminderTime: string;
};

/** Assinaturas e contas do mês (ADR-0043). */
export type SubscriptionDTO = {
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
export type SubscriptionListDTO = { monthlyTotal: MoneyDTO; items: SubscriptionDTO[] };
export type SubscriptionSuggestionDTO = {
  envelopeId: string;
  envelopeName: string;
  description: string;
  amount: MoneyDTO;
  dayOfMonth: number;
};
export type BillDTO = {
  date: string;
  title: string;
  envelopeId: string;
  envelopeName: string;
  amount: MoneyDTO;
  status: "PAID" | "PENDING" | "SKIPPED" | "SCHEDULED";
};

/** Anotação livre da pessoa; `updatedAt` é nulo enquanto ela nunca gravou. */
export type UserNoteDTO = { text: string; updatedAt: string | null };
export type OptionalModulePreferencesDTO = { carteira: boolean; business: boolean; agents: boolean };

export type WebPushSubscriptionDTO = { endpoint: string; keys: { p256dh: string; auth: string } };

export type ParticipantProfile = "MEMBER" | "DEPENDENT";
export type ParticipantDTO = {
  userId: string;
  email: string;
  addedAt: string;
  profile?: ParticipantProfile;
  approvalLimit?: string | null;
  monthlyAllowance?: string | null;
};

// Verbas compartilhadas avançadas (ADR-0041): valores decimais são strings de duas casas.
export type SplitMode = "EQUAL" | "INCOME_PROPORTIONAL";
export type SharingRulesDTO = { splitMode: SplitMode; approvalThreshold: string | null };
export type SharingRulesRequest = { splitMode: string; approvalThreshold: string | null };
export type ProfileRequest = { profile: string; approvalLimit: string | null; monthlyAllowance: string | null };
export type IncomeConsentDTO = { useInSplit: boolean; showAmount: boolean };
export type SplitDTO = { percentage: string | null; shares: { userId: string; share: string; income?: string | null }[] };
export type SettlementDTO = {
  /** Moeda de todos os valores do acerto; ausente equivale a BRL. */
  currency?: CurrencyCode;
  balances: { userId: string; paid: string; fairShare: string; balance: string }[];
  transfers: { from: string; to: string; amount: string }[];
};
export type PendingExpenseDTO = {
  id: string;
  requesterId: string;
  amount: MoneyDTO;
  description: string | null;
  occurredAt: string;
  status: "PENDING" | "APPROVED" | "REJECTED";
};
/** Resposta `202` do registro de gasto que ficou pendente de aprovação. */
export type PendingEntryDTO = { id: string; status: "PENDING" };
export type ParticipantListDTO = { items: ParticipantDTO[] };

export type LedgerEntryRevisionDTO = {
  id: string;
  ledgerEntryId: string;
  action: "EDIT" | "DELETE";
  actorUserId: string;
  previousEnvelopeId: string;
  previousAmount: MoneyDTO;
  previousDescription: string | null;
  changedAt: string;
};
export type LedgerEntryRevisionPageDTO = {
  items: LedgerEntryRevisionDTO[];
  page: number;
  size: number;
  hasNext: boolean;
};
export type HistorySummaryDTO = {
  income: MoneyDTO;
  expenses: MoneyDTO;
  applied: MoneyDTO;
  netBalance: MoneyDTO;
  accumulatedBalance: MoneyDTO;
  monthlyTotals: { month: string; amount: MoneyDTO }[];
  purposeTotals: { purpose: EnvelopePurpose; amount: MoneyDTO }[];
  /** Gastos em outras moedas, que não entram nos totais em BRL. */
  foreignTotals?: MoneyDTO[];
};

export type CreateEntryRequest = {
  kind: "EXPENSE" | "CONTRIBUTION";
  amount: MoneyDTO;
  occurredAt: string;
  description?: string | null;
};

export type LedgerSummaryDTO = {
  income: MoneyDTO & { effectiveFrom: string; changedAt: string } | null;
  allocated: MoneyDTO;
  unallocated: MoneyDTO;
  usagePct: number;
  envelopes: EnvelopeDTO[];
};

export type ExpenseSuggestionItemDTO = {
  envelopeId: string;
  name: string;
  suggestedAmount: MoneyDTO | null;
};

export type ExpenseSuggestionsDTO = {
  asOf: string;
  items: ExpenseSuggestionItemDTO[];
};

export type IncomeDTO = {
  amount: string;
  currency: "BRL";
  effectiveFrom: string;
  changedAt: string;
};

export type IncomeHistoryItemDTO = IncomeDTO & { id: string; changedBy: string };
export type IncomeHistoryPageDTO = { items: IncomeHistoryItemDTO[]; page: number; size: number; hasNext: boolean };
export type ReportId =
  | "expenses-by-purpose"
  | "limit-exceeded-months"
  | "goals-below-target"
  | "period-summary"
  | "tax-support";
export type ReportFormat = "csv" | "xlsx" | "pdf";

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

/** Sinais de sobra do ritual de fechamento mensal. */
export type MonthClosingSignalKind = "UNALLOCATED_INCOME" | "LIMIT_UNUSED" | "GOAL_UNDERFUNDED";

export type MonthClosingSummaryDTO = {
  income: string;
  expenses: string;
  applied: string;
  netBalance: string;
};

export type MonthClosingSignalDTO = {
  kind: MonthClosingSignalKind;
  envelopeId?: string | null;
  name?: string | null;
  amount: string;
};

export type MonthClosingOverrunDTO = {
  envelopeId: string;
  name: string;
  purpose: "LIMIT" | "FIXED";
  amount: string;
};

export type MonthClosingDTO = {
  month: string;
  pending: boolean;
  summary: MonthClosingSummaryDTO;
  signals: MonthClosingSignalDTO[];
  overruns: MonthClosingOverrunDTO[];
};

export type MonthClosingContributionDTO = { envelopeId: string; amount: string };
export type MonthClosingBaseAdjustmentDTO = {
  envelopeId: string;
  newBaseAmount: string;
  version: number;
};
export type MonthClosingActionsRequest = {
  contributions?: MonthClosingContributionDTO[];
  baseAdjustments?: MonthClosingBaseAdjustmentDTO[];
};

export type ExtraIncomeDTO = {
  id: string;
  amount: string;
  currency: string;
  description: string;
  date: string;
  competence: string;
};

export type ExtraIncomeListDTO = { entries: ExtraIncomeDTO[]; total: string; currency: string };

export type ExtraIncomeRequest = { amount: string; description: string; date: string };

export type LedgerKind = "EXPENSE" | "CONTRIBUTION";

export type RecurringEntryDTO = {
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

export type RecurringEntryRequest = {
  kind: LedgerKind;
  amount: MoneyDTO;
  dayOfMonth: number;
  description: string | null;
};

export type PendingOccurrenceDTO = {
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

export type PendingOccurrencesDTO = { current: PendingOccurrenceDTO[]; overdue: PendingOccurrenceDTO[] };

export type ConfirmOccurrenceRequest = { amount?: MoneyDTO; occurredAt?: string };

export type OccurrenceConfirmationDTO = { id: string; status: "CONFIRMED"; ledgerEntryId: string };

export type PortfolioStockLotDetailDTO = {
  id: string;
  quantity: number;
  unitPrice: MoneyDTO;
  acquisitionCost: MoneyDTO;
  purchaseDate: string;
  currentValue: MoneyDTO | null;
  pnl: MoneyDTO | null;
};

export type PortfolioStockPositionDTO = {
  ticker: string;
  quantity: number;
  averagePrice: MoneyDTO;
  acquisitionCost: MoneyDTO;
  currentValue: MoneyDTO | null;
  pnl: MoneyDTO | null;
  /** Instante de mercado da cotação (ISO 8601 UTC); nulo sem cotação. */
  quotedAt: string | null;
  lots: PortfolioStockLotDetailDTO[];
};

export type CdbIndexer = "PREFIXED" | "CDI";

export type PortfolioCdbPositionDTO = {
  id: string;
  principal: MoneyDTO;
  indexer: CdbIndexer;
  /** Percentual do CDI ("110.00"); nulo no prefixado. */
  cdiPercent: string | null;
  estimatedValue: MoneyDTO;
  pnl: MoneyDTO;
  product?: FixedIncomeProduct;
} & Partial<NetEstimateDTO>;

export type FixedIncomeProduct = "CDB" | "LCI" | "LCA";

/** Estimativa para resgate hoje; nula sem acesso premium. */
export type NetEstimateDTO = {
  iof: MoneyDTO | null;
  incomeTax: MoneyDTO | null;
  netValue: MoneyDTO | null;
};

export type TreasuryType = "PREFIXED" | "SELIC" | "IPCA";

export type TreasuryBondDTO = {
  type: TreasuryType;
  maturityDate: string;
  unitPrice: MoneyDTO;
  priceDate: string;
};

export type TreasuryPositionDTO = NetEstimateDTO & {
  id: string;
  type: TreasuryType;
  maturityDate: string;
  quantity: string;
  unitPrice: MoneyDTO;
  cost: MoneyDTO;
  purchaseDate: string;
  currentValue: MoneyDTO | null;
  priceDate: string | null;
  pnl: MoneyDTO | null;
};

export type RegisterTreasuryPositionRequest = {
  type: TreasuryType;
  maturityDate: string;
  quantity: string;
  unitPrice: MoneyDTO;
  purchaseDate: string;
};

export type SavingsDepositDTO = NetEstimateDTO & {
  id: string;
  amount: MoneyDTO;
  depositDate: string;
  balance: MoneyDTO;
};

export type RegisterSavingsDepositRequest = { amount: MoneyDTO; depositDate: string };

export type IncomeType = "DIVIDEND" | "JCP" | "FII_INCOME" | "AMORTIZATION";

export type InvestmentIncomeDTO = {
  id: string;
  ticker: string;
  type: IncomeType;
  paymentDate: string;
  grossAmount: MoneyDTO;
  incomeTax: MoneyDTO | null;
  netAmount: MoneyDTO | null;
};

export type RegisterIncomeRequest = {
  ticker: string;
  type: IncomeType;
  paymentDate: string;
  grossAmount: MoneyDTO;
};

export type ComparisonItemRequest = {
  product: FixedIncomeProduct | "SAVINGS";
  indexer?: CdbIndexer;
  annualRate?: string;
  cdiPercent?: string;
};

export type CompareProductsRequest = { amount: MoneyDTO; days: number; items: ComparisonItemRequest[] };

export type ComparisonDTO = {
  items: {
    product: FixedIncomeProduct | "SAVINGS";
    grossValue: MoneyDTO;
    iof: MoneyDTO;
    incomeTax: MoneyDTO;
    netValue: MoneyDTO;
  }[];
};

export type EvolutionBucketDTO = { cost: MoneyDTO; current: MoneyDTO };

export type EvolutionMonthDTO = {
  month: string;
  complete: boolean;
  fixedIncome: EvolutionBucketDTO;
  treasury: EvolutionBucketDTO;
  savings: EvolutionBucketDTO;
  stocks: EvolutionBucketDTO;
  fiis: EvolutionBucketDTO;
  fiagros: EvolutionBucketDTO;
};

export type PortfolioSummaryDTO = {
  complete: boolean;
  totalCost: MoneyDTO;
  totalCurrent: MoneyDTO;
  totalPnl: MoneyDTO;
  stocks: PortfolioStockPositionDTO[];
  cdbs: PortfolioCdbPositionDTO[];
  totalNet?: MoneyDTO | null;
  totalIncome?: MoneyDTO;
  fiis?: PortfolioStockPositionDTO[];
  fiagros?: PortfolioStockPositionDTO[];
  treasuries?: TreasuryPositionDTO[];
  savings?: SavingsDepositDTO[];
};

export type AssetType = "STOCK" | "FII" | "FIAGRO";

export type RegisterStockLotRequest = {
  ticker: string;
  quantity: number;
  unitPrice: MoneyDTO;
  purchaseDate: string;
  assetType?: AssetType;
};

export type StockQuoteDTO = { price: MoneyDTO; quotedAt: string };

export type StockLotDTO = {
  id: string;
  ticker: string;
  quantity: number;
  unitPrice: MoneyDTO;
  acquisitionCost: MoneyDTO;
  purchaseDate: string;
  createdAt: string;
  currentQuote: StockQuoteDTO | null;
  currentValue: MoneyDTO | null;
  assetType?: AssetType;
};

/** Prefixado envia `annualRate` (decimal, "0.1250"); CDI envia `cdiPercent` (percentual, "110.00"). */
export type RegisterCdbRequest = {
  principal: MoneyDTO;
  indexer?: CdbIndexer;
  annualRate?: string;
  cdiPercent?: string;
  startDate: string;
  maturityDate: string;
  product?: FixedIncomeProduct;
};

export type CdbPositionDTO = {
  id: string;
  principal: MoneyDTO;
  indexer: CdbIndexer;
  annualRate: string | null;
  cdiPercent: string | null;
  startDate: string;
  maturityDate: string;
  estimatedValue: MoneyDTO;
  createdAt: string;
  product?: FixedIncomeProduct;
} & Partial<NetEstimateDTO>;

export type TimelineItemType =
  | "EXPENSE"
  | "INCOME"
  | "RECURRING_CONFIRMED"
  | "EXPENSE_EDITED"
  | "EXPENSE_DELETED"
  | "MONTH_CLOSING";

export type TimelineItemDTO = {
  id: string;
  type: TimelineItemType;
  occurredAt: string;
  createdAt: string;
  amount?: MoneyDTO;
  description: string | null;
  envelopeId?: string;
  authorId?: string;
  entryId?: string | null;
  summary?: string | null;
};

export type TimelineTotalsDTO = { income: MoneyDTO; expenses: MoneyDTO; balance: MoneyDTO; foreignExpenses?: MoneyDTO[] };

// totals só vem na primeira página; com cursor é null.
export type TimelinePageDTO = { items: TimelineItemDTO[]; nextCursor: string | null; totals?: TimelineTotalsDTO | null };

export type StatementSource = "STATEMENT" | "CARD";

export type ImportConfirmLineDTO = {
  fingerprint: string;
  occurredAt: string;
  amount: string;
  description: string;
  envelopeId: string;
};

/** Linha rejeitada pode vir sem data ou valor. */
export type ImportPreviewLineDTO = Omit<ImportConfirmLineDTO, "occurredAt" | "amount"> & {
  occurredAt: string | null;
  amount: string | null;
  status: "NEW" | "ALREADY_IMPORTED" | "POSSIBLE_DUPLICATE" | "IGNORED" | "REJECTED";
  reason: string | null;
};

export type StockImportConfirmLineDTO = {
  ticker: string;
  quantity: number;
  unitPrice: MoneyDTO;
  purchaseDate: string;
  assetType: AssetType;
  acceptDuplicate: boolean;
  /** Só conta para o casamento de duplicados; a API nunca a cria. */
  matchOnly?: boolean;
};

/** Linha rejeitada vem só com posição, situação e motivo; os demais campos são nulos. */
export type StockImportPreviewLineDTO = Omit<StockImportConfirmLineDTO, "acceptDuplicate" | "matchOnly"> & {
  row: number;
  status: "NEW" | "DUPLICATE" | "REJECTED";
  reason: string | null;
};

export type BudgetSplitTemplate = "SIXTY_TWENTY" | "FIFTY_THIRTY_TWENTY" | "CUSTOM";

export type BudgetSplitPurpose = "FIXED" | "LIMIT" | "GOAL";

export type BudgetSplitPartDTO = {
  name: string;
  purpose: BudgetSplitPurpose;
  wealthAllocation: boolean;
  percentage: number;
};

export type BudgetSplitDTO = {
  /** Nulos sem renda cadastrada. */
  income: MoneyDTO | null;
  available: MoneyDTO | null;
  split: { template: BudgetSplitTemplate; parts: BudgetSplitPartDTO[] } | null;
};

export type ConfirmBudgetSplitRequest = {
  template: BudgetSplitTemplate;
  parts: BudgetSplitPartDTO[];
  envelopes: { name: string; purpose: BudgetSplitPurpose; wealthAllocation: boolean; amount: MoneyDTO }[];
  expectedAvailable: MoneyDTO;
};

export class ApiError extends Error {
  public readonly requiredMinimum?: string;
  public readonly shortfall?: string;
  public readonly excess?: string;
  /** Só em `INCOME_CONSENT_MISSING`: quem ainda não consentiu o uso da renda. */
  public readonly missingUserIds?: string[];
  constructor(
    public readonly status: number,
    public readonly code: string,
    public readonly detail: string,
    public readonly title: string,
    extra?: { requiredMinimum?: string; shortfall?: string; excess?: string; currency?: string; missingUserIds?: string[] },
  ) {
    super(detail || title);
    this.requiredMinimum = extra?.requiredMinimum;
    this.shortfall = extra?.shortfall;
    this.excess = extra?.excess;
    this.missingUserIds = extra?.missingUserIds;
  }
}

async function parseProblem(response: Response): Promise<ApiError> {
  let body: unknown = null;
  try {
    body = await response.json();
  } catch {
    // ignore
  }
  if (body && typeof body === "object" && "code" in body) {
    const p = body as {
      code: string;
      detail: string;
      title: string;
      status: number;
      requiredMinimum?: string;
      shortfall?: string;
      excess?: string;
      currency?: string;
      missingUserIds?: string[];
    };
    return new ApiError(response.status, p.code ?? "unknown", p.detail ?? "", p.title ?? "", {
      requiredMinimum: p.requiredMinimum,
      shortfall: p.shortfall,
      excess: p.excess,
      currency: p.currency,
      missingUserIds: p.missingUserIds,
    });
  }
  return new ApiError(response.status, "unknown", `Erro ${response.status}`, "Erro");
}

async function handleResponse<T>(response: Response): Promise<T> {
  if (response.ok) {
    if (response.status === 204) return undefined as unknown as T;
    return (await response.json()) as T;
  }
  throw await parseProblem(response);
}

/** Nome que a API informou no anexo, ou {@code fallback}. */
function attachmentName(response: Response, fallback: string): string {
  const disposition = response.headers.get("Content-Disposition") ?? "";
  const encodedName = /filename\*=(?:UTF-8'')?([^;\s]+)/i.exec(disposition)?.[1]
    ?? /filename="?([^";]+)"?/i.exec(disposition)?.[1];
  return encodedName ? decodeURIComponent(encodedName) : fallback;
}

export function createApiClient(authClient: AuthClient) {
  const investments = "/api/v1/investments";
  const getInvestments = <T,>(path: string) =>
    authClient.request(`${investments}/${path}`).then(handleResponse<T>);
  const postInvestments = <T,>(path: string, body: unknown) =>
    authClient
      .request(`${investments}/${path}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body),
      })
      .then(handleResponse<T>);
  const deleteInvestments = (path: string, id: string) =>
    authClient
      .request(`${investments}/${path}/${encodeURIComponent(id)}`, { method: "DELETE" })
      .then(handleResponse<void>);

  const business = "/api/v1/business";
  const sendJson = (method: string, body: unknown) => ({
    method,
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });

  return {
    /** Nulo sem perfil ativo (404). */
    getBusinessProfile(): Promise<BusinessProfileDTO | null> {
      return authClient.request(`${business}/profile`).then((response) =>
        response.status === 404 ? null : handleResponse<BusinessProfileDTO>(response));
    },
    saveBusinessProfile(body: BusinessProfileDTO): Promise<BusinessProfileDTO> {
      return authClient.request(`${business}/profile`, sendJson("PUT", body)).then(handleResponse<BusinessProfileDTO>);
    },
    deleteBusinessProfile: () =>
      authClient.request(`${business}/profile`, { method: "DELETE" }).then(handleResponse<void>),
    listBusinessRevenues: (year: number) =>
      authClient.request(`${business}/revenues?year=${year}`).then(handleResponse<{ items: BusinessRevenueDTO[] }>),
    createBusinessRevenue: (body: BusinessRevenueRequest) =>
      authClient.request(`${business}/revenues`, sendJson("POST", body)).then(handleResponse<BusinessRevenueDTO>),
    deleteBusinessRevenue: (id: string) =>
      authClient.request(`${business}/revenues/${encodeURIComponent(id)}`, { method: "DELETE" }).then(handleResponse<void>),
    getBusinessSummary: (year: number) =>
      authClient.request(`${business}/revenues/summary?year=${year}`).then(handleResponse<BusinessSummaryDTO>),
    listDas: () => authClient.request(`${business}/das`).then(handleResponse<{ items: DasDTO[] }>),
    setDasPaid: (competence: string, paid: boolean) =>
      authClient
        .request(`${business}/das/${encodeURIComponent(competence)}`, { method: paid ? "PUT" : "DELETE" })
        .then(handleResponse<void>),
    previewStatementImport(file: File, source: StatementSource): Promise<{ lines: ImportPreviewLineDTO[] }> {
      const body = new FormData();
      body.set("file", file);
      body.set("source", source);
      // Sem Content-Type: o navegador define o boundary do multipart.
      return authClient
        .request("/api/v1/imports/preview", { method: "POST", body })
        .then(handleResponse<{ lines: ImportPreviewLineDTO[] }>);
    },
    confirmStatementImport(lines: ImportConfirmLineDTO[]): Promise<{ created: number; skipped: number }> {
      return authClient
        .request("/api/v1/imports", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ lines }),
        })
        .then(handleResponse<{ created: number; skipped: number }>);
    },
    getEnvelopes(month?: string): Promise<EnvelopeDTO[]> {
      const qs = month ? `?month=${encodeURIComponent(month)}` : "";
      return authClient.request(`/api/v1/envelopes${qs}`).then(handleResponse<EnvelopeDTO[]>);
    },
    getBudgetSplit(): Promise<BudgetSplitDTO> {
      return authClient.request("/api/v1/envelopes/budget-split").then(handleResponse<BudgetSplitDTO>);
    },
    confirmBudgetSplit(body: ConfirmBudgetSplitRequest): Promise<EnvelopeDTO[]> {
      return authClient
        .request("/api/v1/envelopes/budget-split", sendJson("POST", body))
        .then(handleResponse<EnvelopeDTO[]>);
    },
    getEnvelope(id: string): Promise<EnvelopeDTO> {
      return authClient.request(`/api/v1/envelopes/${encodeURIComponent(id)}`).then(handleResponse<EnvelopeDTO>);
    },
    createEnvelope(dto: CreateEnvelopeRequest): Promise<EnvelopeDTO> {
      return authClient
        .request("/api/v1/envelopes", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(dto),
        })
        .then(handleResponse<EnvelopeDTO>);
    },
    updateEnvelope(id: string, dto: UpdateEnvelopeRequest): Promise<EnvelopeDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(id)}`, {
          method: "PATCH",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(dto),
        })
        .then(handleResponse<EnvelopeDTO>);
    },
    archiveEnvelope(id: string): Promise<void> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(id)}/archive`, { method: "POST" })
        .then(handleResponse<void>);
    },
    resetGoal(id: string): Promise<void> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(id)}/reset-goal`, { method: "POST" })
        .then(handleResponse<void>);
    },
    getEntries(envelopeId: string, month?: string): Promise<{ items: LedgerEntryDTO[]; page: number; size: number; hasNext: boolean }> {
      const qs = month ? `?month=${encodeURIComponent(month)}` : "";
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/entries${qs}`)
        .then((r) => handleResponse<{ items: LedgerEntryDTO[]; page: number; size: number; hasNext: boolean }>(r));
    },
    createEntry(envelopeId: string, dto: CreateEntryRequest): Promise<LedgerEntryDTO | PendingEntryDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/entries`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(dto),
        })
        .then(handleResponse<LedgerEntryDTO | PendingEntryDTO>);
    },
    getLedgerSummary(month?: string): Promise<LedgerSummaryDTO> {
      const qs = month ? `?month=${encodeURIComponent(month)}` : "";
      return authClient.request(`/api/v1/ledger/summary${qs}`).then(handleResponse<LedgerSummaryDTO>);
    },
    getLimitSpendingPace(month: string): Promise<LimitSpendingPaceRowDTO[]> {
      const qs = `?month=${encodeURIComponent(month)}`;
      return authClient.request(`/api/v1/reports/limit-spending-pace${qs}`).then(handleResponse<LimitSpendingPaceRowDTO[]>);
    },
    getMonthClosing(month?: string): Promise<MonthClosingDTO> {
      const qs = month ? `?month=${encodeURIComponent(month)}` : "";
      return authClient.request(`/api/v1/month-closing${qs}`).then(handleResponse<MonthClosingDTO>);
    },
    acknowledgeMonthClosing(month: string): Promise<void> {
      return authClient
        .request(`/api/v1/month-closing/${encodeURIComponent(month)}/ack`, { method: "POST" })
        .then(handleResponse<void>);
    },
    postMonthClosingActions(month: string, body: MonthClosingActionsRequest): Promise<void> {
      return authClient
        .request(`/api/v1/month-closing/${encodeURIComponent(month)}/actions`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<void>);
    },
    projectBalance(dto: ProjectionRequest): Promise<ProjectionDTO> {
      return authClient
        .request("/api/v1/projections", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(dto),
        })
        .then(handleResponse<ProjectionDTO>);
    },
    getExpenseSuggestions(): Promise<ExpenseSuggestionsDTO> {
      return authClient
        .request("/api/v1/ledger/expense-suggestions")
        .then(handleResponse<ExpenseSuggestionsDTO>);
    },
    getIncome(month?: string): Promise<IncomeDTO> {
      const qs = month ? `?month=${encodeURIComponent(month)}` : "";
      return authClient.request(`/api/v1/income${qs}`).then(handleResponse<IncomeDTO>);
    },
    putIncome(amount: string): Promise<IncomeDTO> {
      return authClient
        .request("/api/v1/income", {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ amount }),
        })
        .then(handleResponse<IncomeDTO>);
    },
    getIncomeHistory(page = 0, size = 20): Promise<IncomeHistoryPageDTO> {
      return authClient
        .request(`/api/v1/income/history?page=${page}&size=${size}`)
        .then(handleResponse<IncomeHistoryPageDTO>);
    },
    getHistory(
      from: string,
      to: string,
      page = 0,
      size = 10,
      includeDeleted = false,
      filters: HistoryFilters = {},
    ): Promise<HistoryPageDTO> {
      const params = new URLSearchParams({ from, to, page: String(page), size: String(size) });
      if (includeDeleted) params.set("includeDeleted", "true");
      const q = filters.q?.trim();
      if (q) params.set("q", q);
      if (filters.envelopeId) params.set("envelopeId", filters.envelopeId);
      if (filters.author) params.set("author", filters.author);
      return authClient.request(`/api/v1/history?${params}`).then(handleResponse<HistoryPageDTO>);
    },
    getTimeline(from: string, to: string, options: { cursor?: string; size?: number; types?: TimelineItemType[]; q?: string } = {}): Promise<TimelinePageDTO> {
      const params = new URLSearchParams({ from, to });
      if (options.cursor) params.set("cursor", options.cursor);
      if (options.size) params.set("size", String(options.size));
      if (options.types?.length) params.set("types", options.types.join(","));
      if (options.q) params.set("q", options.q);
      return authClient.request(`/api/v1/timeline?${params}`).then(handleResponse<TimelinePageDTO>);
    },
    getHistorySummary(from: string, to: string): Promise<HistorySummaryDTO> {
      const params = new URLSearchParams({ from, to });
      return authClient.request(`/api/v1/history/summary?${params}`).then(handleResponse<HistorySummaryDTO>);
    },
    async downloadReport(type: ReportId, from: string, to: string, format: ReportFormat): Promise<{ blob: Blob; filename: string }> {
      // o apoio ao IR é anual: a API recebe só o ano
      const params = new URLSearchParams(type === "tax-support" ? { year: from.slice(0, 4), format } : { from, to, format });
      const response = await authClient.request(`/api/v1/reports/${type}?${params}`);
      if (!response.ok) throw await parseProblem(response);
      const filename = attachmentName(response, `${type}_${from}_${to}.${format}`);
      return { blob: await response.blob(), filename };
    },
    async exportPersonalData(): Promise<Blob> {
      const response = await authClient.request("/api/v1/privacy/export");
      if (!response.ok) throw await parseProblem(response);
      return response.blob();
    },
    async deleteAccount(proof: { password: string } | { reauthToken: string }): Promise<void> {
      const response = await authClient.request("/api/v1/privacy/account", {
        method: "DELETE",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(proof),
      });
      if (!response.ok) throw await parseProblem(response);
    },
    async startOAuthReauth(provider: "google" | "github"): Promise<string> {
      const response = await authClient.request(`/api/v1/auth/oauth/${provider}/reauth-url`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ client: "web" }),
      });
      if (!response.ok) throw await parseProblem(response);
      const body = await response.json() as { authorizationUrl: string };
      return body.authorizationUrl;
    },
    updateHistoryEntry(id: string, dto: { envelopeId: string; amount: MoneyDTO; description?: string | null }): Promise<LedgerEntryDTO> {
      return authClient.request(`/api/v1/ledger/entries/${encodeURIComponent(id)}`, {
        method: "PATCH", headers: { "Content-Type": "application/json" }, body: JSON.stringify(dto),
      }).then(handleResponse<LedgerEntryDTO>);
    },
    deleteHistoryEntry(id: string): Promise<void> {
      return authClient.request(`/api/v1/ledger/entries/${encodeURIComponent(id)}`, { method: "DELETE" }).then(handleResponse<void>);
    },
    listEntryRevisions(id: string, page = 0, size = 20): Promise<LedgerEntryRevisionPageDTO> {
      const params = new URLSearchParams({ page: String(page), size: String(size) });
      return authClient
        .request(`/api/v1/ledger/entries/${encodeURIComponent(id)}/revisions?${params}`)
        .then(handleResponse<LedgerEntryRevisionPageDTO>);
    },
    listAlerts(): Promise<AlertListDTO> {
      return authClient.request("/api/v1/alerts").then(handleResponse<AlertListDTO>);
    },
    dismissAlert(id: string): Promise<void> {
      return authClient.request(`/api/v1/alerts/${encodeURIComponent(id)}/dismiss`, { method: "POST" })
        .then(handleResponse<void>);
    },
    listParticipants(envelopeId: string): Promise<ParticipantListDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/participants`)
        .then(handleResponse<ParticipantListDTO>);
    },
    inviteParticipant(envelopeId: string, email: string): Promise<ParticipantDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/participants`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ email }),
        })
        .then(handleResponse<ParticipantDTO>);
    },
    removeParticipant(envelopeId: string, userId: string): Promise<void> {
      return authClient
        .request(
          `/api/v1/envelopes/${encodeURIComponent(envelopeId)}/participants/${encodeURIComponent(userId)}`,
          { method: "DELETE" },
        )
        .then(handleResponse<void>);
    },
    getSharingRules(envelopeId: string): Promise<SharingRulesDTO> {
      return authClient.request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/sharing-rules`)
        .then(handleResponse<SharingRulesDTO>);
    },
    updateSharingRules(envelopeId: string, body: SharingRulesRequest): Promise<SharingRulesDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/sharing-rules`, {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<SharingRulesDTO>);
    },
    setParticipantProfile(envelopeId: string, userId: string, body: ProfileRequest): Promise<ParticipantDTO> {
      return authClient
        .request(
          `/api/v1/envelopes/${encodeURIComponent(envelopeId)}/participants/${encodeURIComponent(userId)}/profile`,
          { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) },
        )
        .then(handleResponse<ParticipantDTO>);
    },
    getIncomeConsent(envelopeId: string): Promise<IncomeConsentDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/participants/me/income-consent`)
        .then(handleResponse<IncomeConsentDTO>);
    },
    updateIncomeConsent(envelopeId: string, body: IncomeConsentDTO): Promise<IncomeConsentDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/participants/me/income-consent`, {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<IncomeConsentDTO>);
    },
    getSplit(envelopeId: string, month: string): Promise<SplitDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/split?month=${encodeURIComponent(month)}`)
        .then(handleResponse<SplitDTO>);
    },
    /** Sem período só em viagem: o acerto cobre a viagem inteira. */
    getSettlement(envelopeId: string, from?: string, to?: string): Promise<SettlementDTO> {
      const period = from && to ? `?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}` : "";
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/settlement${period}`)
        .then(handleResponse<SettlementDTO>);
    },
    registerSettlementPayment(envelopeId: string, body: { payerId: string; amount: string }): Promise<unknown> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/settlement/payments`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<unknown>);
    },
    listApprovals(envelopeId: string): Promise<{ items: PendingExpenseDTO[] }> {
      return authClient.request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/approvals`)
        .then(handleResponse<{ items: PendingExpenseDTO[] }>);
    },
    approveExpense(envelopeId: string, id: string): Promise<PendingExpenseDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/approvals/${encodeURIComponent(id)}/approve`, { method: "POST" })
        .then(handleResponse<PendingExpenseDTO>);
    },
    rejectExpense(envelopeId: string, id: string): Promise<PendingExpenseDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/approvals/${encodeURIComponent(id)}/reject`, { method: "POST" })
        .then(handleResponse<PendingExpenseDTO>);
    },
    listExtraIncome(month: string): Promise<ExtraIncomeListDTO> {
      return authClient
        .request(`/api/v1/income/extra?month=${encodeURIComponent(month)}`)
        .then(handleResponse<ExtraIncomeListDTO>);
    },
    createExtraIncome(body: ExtraIncomeRequest): Promise<ExtraIncomeDTO> {
      return authClient
        .request("/api/v1/income/extra", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<ExtraIncomeDTO>);
    },
    deleteExtraIncome(id: string): Promise<void> {
      return authClient
        .request(`/api/v1/income/extra/${encodeURIComponent(id)}`, { method: "DELETE" })
        .then(handleResponse<void>);
    },
    listRecurringEntries(envelopeId: string): Promise<RecurringEntryDTO[]> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/recurring-entries`)
        .then(handleResponse<RecurringEntryDTO[]>);
    },
    createRecurringEntry(envelopeId: string, body: RecurringEntryRequest): Promise<RecurringEntryDTO> {
      return authClient
        .request(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/recurring-entries`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<RecurringEntryDTO>);
    },
    updateRecurringEntry(
      envelopeId: string,
      recurringId: string,
      body: RecurringEntryRequest & { active: boolean },
    ): Promise<RecurringEntryDTO> {
      return authClient
        .request(
          `/api/v1/envelopes/${encodeURIComponent(envelopeId)}/recurring-entries/${encodeURIComponent(recurringId)}`,
          { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) },
        )
        .then(handleResponse<RecurringEntryDTO>);
    },
    deleteRecurringEntry(envelopeId: string, recurringId: string): Promise<void> {
      return authClient
        .request(
          `/api/v1/envelopes/${encodeURIComponent(envelopeId)}/recurring-entries/${encodeURIComponent(recurringId)}`,
          { method: "DELETE" },
        )
        .then(handleResponse<void>);
    },
    listPendingOccurrences(): Promise<PendingOccurrencesDTO> {
      return authClient.request("/api/v1/recurring-occurrences/pending").then(handleResponse<PendingOccurrencesDTO>);
    },
    confirmOccurrence(occurrenceId: string, body?: ConfirmOccurrenceRequest): Promise<OccurrenceConfirmationDTO> {
      return authClient
        .request(`/api/v1/recurring-occurrences/${encodeURIComponent(occurrenceId)}/confirm`, {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body ?? {}),
        })
        .then(handleResponse<OccurrenceConfirmationDTO>);
    },
    discardOccurrence(occurrenceId: string): Promise<void> {
      return authClient
        .request(`/api/v1/recurring-occurrences/${encodeURIComponent(occurrenceId)}/discard`, { method: "POST" })
        .then(handleResponse<void>);
    },
    getNotificationPreferences(): Promise<NotificationPreferencesDTO> {
      return authClient.request("/api/v1/notifications/preferences").then(handleResponse<NotificationPreferencesDTO>);
    },
    updateNotificationPreferences(body: NotificationPreferencesDTO): Promise<NotificationPreferencesDTO> {
      return authClient
        .request("/api/v1/notifications/preferences", {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<NotificationPreferencesDTO>);
    },
    getSubscriptions(): Promise<SubscriptionListDTO> {
      return authClient.request("/api/v1/subscriptions").then(handleResponse<SubscriptionListDTO>);
    },
    getSubscriptionSuggestions(): Promise<{ items: SubscriptionSuggestionDTO[] }> {
      return authClient
        .request("/api/v1/subscriptions/suggestions")
        .then(handleResponse<{ items: SubscriptionSuggestionDTO[] }>);
    },
    getBillCalendar(month: string): Promise<{ month: string; items: BillDTO[] }> {
      return authClient
        .request(`/api/v1/subscriptions/calendar?month=${encodeURIComponent(month)}`)
        .then(handleResponse<{ month: string; items: BillDTO[] }>);
    },
    acceptSubscriptionSuggestion(body: {
      envelopeId: string;
      description: string;
      amount: MoneyDTO;
      dayOfMonth: number;
    }): Promise<void> {
      return authClient
        .request("/api/v1/subscriptions/suggestions/accept", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<void>);
    },
    dismissSubscriptionSuggestion(envelopeId: string, description: string): Promise<void> {
      return authClient
        .request("/api/v1/subscriptions/suggestions/dismiss", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ envelopeId, description }),
        })
        .then(handleResponse<void>);
    },
    getOptionalModulePreferences(): Promise<OptionalModulePreferencesDTO> {
      return authClient.request("/api/v1/users/me/preferences").then(handleResponse<OptionalModulePreferencesDTO>);
    },
    updateOptionalModulePreferences(body: OptionalModulePreferencesDTO): Promise<OptionalModulePreferencesDTO> {
      return authClient
        .request("/api/v1/users/me/preferences", {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<OptionalModulePreferencesDTO>);
    },
    getUserNote(): Promise<UserNoteDTO> {
      return authClient.request("/api/v1/users/me/note").then(handleResponse<UserNoteDTO>);
    },
    updateUserNote(text: string): Promise<UserNoteDTO> {
      return authClient
        .request("/api/v1/users/me/note", {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ text }),
        })
        .then(handleResponse<UserNoteDTO>);
    },
    /** `null` quando o servidor está sem chaves VAPID e o push fica desligado. */
    getWebPushPublicKey(): Promise<string | null> {
      return authClient
        .request("/api/v1/notifications/web-push/public-key")
        .then(handleResponse<{ publicKey: string | null }>)
        .then((body) => body.publicKey);
    },
    registerWebPushSubscription(subscription: WebPushSubscriptionDTO): Promise<void> {
      return authClient
        .request("/api/v1/notifications/web-push/subscriptions", {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(subscription),
        })
        .then(handleResponse<void>);
    },
    removeWebPushSubscription(endpoint: string): Promise<void> {
      return authClient
        .request("/api/v1/notifications/web-push/subscriptions/remove", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ endpoint }),
        })
        .then(handleResponse<void>);
    },
    getPortfolioSummary(): Promise<PortfolioSummaryDTO> {
      return authClient.request("/api/v1/investments/summary").then(handleResponse<PortfolioSummaryDTO>);
    },
    async downloadStockImportTemplate(): Promise<{ blob: Blob; filename: string }> {
      const response = await authClient.request(`${investments}/stocks/import/template`);
      if (!response.ok) throw await parseProblem(response);
      return { blob: await response.blob(), filename: attachmentName(response, "modelo-carteira.xlsx") };
    },
    previewStockImport(file: File): Promise<{ lines: StockImportPreviewLineDTO[] }> {
      const body = new FormData();
      body.set("file", file);
      // Sem Content-Type: o navegador define o boundary do multipart.
      return authClient
        .request(`${investments}/stocks/import/preview`, { method: "POST", body })
        .then(handleResponse<{ lines: StockImportPreviewLineDTO[] }>);
    },
    confirmStockImport(lines: StockImportConfirmLineDTO[]): Promise<{ created: number; skipped: number }> {
      return postInvestments<{ created: number; skipped: number }>("stocks/import", { lines });
    },
    registerStockLot(body: RegisterStockLotRequest): Promise<StockLotDTO> {
      return authClient
        .request("/api/v1/investments/stocks", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<StockLotDTO>);
    },
    deleteStockLot(id: string): Promise<void> {
      return authClient
        .request(`/api/v1/investments/stocks/${encodeURIComponent(id)}`, { method: "DELETE" })
        .then(handleResponse<void>);
    },
    changeStockAssetType(ticker: string, assetType: AssetType): Promise<void> {
      return authClient
        .request(`${investments}/stocks/tickers/${encodeURIComponent(ticker)}/asset-type`, {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ assetType }),
        })
        .then(handleResponse<void>);
    },
    registerCdb(body: RegisterCdbRequest): Promise<CdbPositionDTO> {
      return authClient
        .request("/api/v1/investments/cdbs", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        })
        .then(handleResponse<CdbPositionDTO>);
    },
    deleteCdb(id: string): Promise<void> {
      return authClient
        .request(`/api/v1/investments/cdbs/${encodeURIComponent(id)}`, { method: "DELETE" })
        .then(handleResponse<void>);
    },
    listTreasuryBonds: () => getInvestments<TreasuryBondDTO[]>("treasury-bonds"),
    listTreasuryPositions: () => getInvestments<TreasuryPositionDTO[]>("treasury-positions"),
    registerTreasuryPosition: (body: RegisterTreasuryPositionRequest) =>
      postInvestments<TreasuryPositionDTO>("treasury-positions", body),
    deleteTreasuryPosition: (id: string) => deleteInvestments("treasury-positions", id),
    listSavingsDeposits: () => getInvestments<SavingsDepositDTO[]>("savings-deposits"),
    registerSavingsDeposit: (body: RegisterSavingsDepositRequest) =>
      postInvestments<SavingsDepositDTO>("savings-deposits", body),
    deleteSavingsDeposit: (id: string) => deleteInvestments("savings-deposits", id),
    listIncomes: () => getInvestments<InvestmentIncomeDTO[]>("incomes"),
    registerIncome: (body: RegisterIncomeRequest) => postInvestments<InvestmentIncomeDTO>("incomes", body),
    deleteIncome: (id: string) => deleteInvestments("incomes", id),
    compareProducts: (body: CompareProductsRequest) => postInvestments<ComparisonDTO>("comparisons", body),
    getPortfolioEvolution: () => getInvestments<EvolutionMonthDTO[]>("evolution"),
  };
}

export type ApiClient = ReturnType<typeof createApiClient>;
