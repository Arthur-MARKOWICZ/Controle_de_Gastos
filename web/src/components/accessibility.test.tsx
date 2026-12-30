import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import axe from "axe-core";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { AgentsPage } from "./AgentsPage/AgentsPage";
import { AppShell } from "./AppShell/AppShell";
import { AuthScreen } from "./AuthScreen/AuthScreen";
import { BudgetSplitPage } from "./BudgetSplitPage/BudgetSplitPage";
import { BalanceSimulation } from "./BalanceSimulation/BalanceSimulation";
import { Dashboard } from "./Dashboard/Dashboard";
import { HiddenModuleNotice } from "./HiddenModuleNotice/HiddenModuleNotice";
import { HistoryPage } from "./HistoryPage/HistoryPage";
import { OptionalModulesSection } from "./OptionalModulesSection/OptionalModulesSection";
import { ReportsPage } from "./ReportsPage/ReportsPage";
import { VerbasPage } from "./VerbasPage/VerbasPage";
import { ThemeProvider } from "../theme/ThemeProvider";
import { THEME_STORAGE_KEY, type ThemePreference } from "../theme/theme";

beforeAll(() => {
  HTMLDialogElement.prototype.showModal = vi.fn(function (this: HTMLDialogElement) {
    this.open = true;
  });
  HTMLDialogElement.prototype.close = vi.fn(function (this: HTMLDialogElement) {
    this.open = false;
  });
});

const searchParams = vi.hoisted(() => ({ view: null as string | null }));

vi.mock("next/navigation", () => ({
  useSearchParams: () => ({ get: (key: string) => (key === "view" ? searchParams.view : null) }),
  useRouter: () => ({ push: vi.fn() }),
}));

vi.mock("next/link", () => ({
  default: ({ children, href, ...props }: { children: React.ReactNode; href: string }) => (
    <a href={href} {...props}>{children}</a>
  ),
}));

const authClient = vi.hoisted(() => ({ request: vi.fn() }));

vi.mock("../auth/auth-context", () => ({
  useAuth: () => ({ client: authClient, state: "authenticated" }),
}));

const envelope = {
  id: "1",
  name: "Combustível",
  purpose: "LIMIT",
  baseAmount: { amount: "400.00", currency: "BRL" },
  available: { amount: "240.00", currency: "BRL" },
  isNegative: false,
  role: "OWNER",
  wealthAllocation: false,
  createdAt: new Date().toISOString(),
  archivedAt: null,
  version: 0,
};

const travel = {
  ...envelope,
  id: "2",
  name: "Europa",
  purpose: "TRAVEL",
  currency: "EUR",
  baseAmount: { amount: "0.00", currency: "EUR" },
  available: { amount: "-220.00", currency: "EUR" },
  isNegative: true,
  travel: {
    plannedAmount: { amount: "1500.00", currency: "EUR" },
    spentAmount: { amount: "1720.00", currency: "EUR" },
    remainingAmount: { amount: "0.00", currency: "EUR" },
    exceededAmount: { amount: "220.00", currency: "EUR" },
    startDate: "2027-01-20",
    endDate: "2027-02-05",
  },
};

vi.mock("../hooks/useEnvelopes", () => ({
  useEnvelopes: () => ({
    envelopes: [envelope],
    loading: false,
    error: null,
    refresh: vi.fn(),
    setEnvelopes: vi.fn(),
  }),
}));

vi.mock("../hooks/useLedgerSummary", () => ({
  useLedgerSummary: () => ({
    summary: {
      income: { amount: "5000.00", currency: "BRL", effectiveFrom: "2026-08", changedAt: new Date().toISOString() },
      allocated: { amount: "4250.00", currency: "BRL" },
      unallocated: { amount: "750.00", currency: "BRL" },
      usagePct: 85,
      envelopes: [envelope, travel],
    },
    loading: false,
    error: null,
    refresh: vi.fn(),
    setSummary: vi.fn(),
  }),
}));

vi.mock("../hooks/useIncome", () => ({
  useIncome: () => ({
    income: { amount: "5000.00", currency: "BRL", effectiveFrom: "2026-08", changedAt: new Date().toISOString() },
    loading: false,
    error: null,
    notConfigured: false,
    refresh: vi.fn(),
    setIncome: vi.fn(),
  }),
  useIncomeHistory: () => ({
    data: { items: [], page: 0, size: 20, hasNext: false },
    loading: false,
    error: null,
    page: 0,
    load: vi.fn(),
    refresh: vi.fn(),
  }),
}));

vi.mock("../lib/api", async (importOriginal) => {
  const original = await importOriginal<typeof import("../lib/api")>();
  return {
    ...original,
    createApiClient: () => ({
      getUserNote: vi.fn().mockResolvedValue({ text: "", updatedAt: null }),
      updateUserNote: vi.fn().mockResolvedValue({ text: "", updatedAt: null }),
      getHistory: vi.fn().mockResolvedValue({
        items: [
          {
            purpose: "LIMIT",
            envelopeName: "Combustível",
            role: "OWNER",
            entry: {
              id: "entry-1",
              envelopeId: "1",
              amount: { amount: "50.00", currency: "BRL" },
              occurredAt: "2026-08-10",
              description: "Gasolina",
              deletedAt: null,
            },
          },
        ],
        page: 0,
        size: 10,
        hasNext: false,
      }),
      getTimeline: vi.fn().mockResolvedValue({
        items: [
          { id: "t1", type: "EXPENSE", occurredAt: "2026-08-10", createdAt: "2026-08-10T10:00:00Z", amount: { amount: "50.00", currency: "BRL" }, description: "Gasolina" },
          { id: "t2", type: "EXPENSE_EDITED", occurredAt: "2026-08-10", createdAt: "2026-08-10T11:00:00Z", amount: { amount: "55.00", currency: "BRL" }, description: "Gasolina", summary: "R$ 50,00 → R$ 55,00" },
          { id: "t3", type: "MONTH_CLOSING", occurredAt: "2026-08-09", createdAt: "2026-08-09T11:00:00Z", description: "Julho" },
        ],
        nextCursor: "abc",
      }),
      getHistorySummary: vi.fn().mockResolvedValue({
        income: { amount: "5000.00", currency: "BRL" },
        expenses: { amount: "1200.00", currency: "BRL" },
        applied: { amount: "0.00", currency: "BRL" },
        netBalance: { amount: "3800.00", currency: "BRL" },
        accumulatedBalance: { amount: "2400.00", currency: "BRL" },
        monthlyTotals: [],
        purposeTotals: [],
      }),
      getEnvelopes: vi.fn().mockResolvedValue([envelope]),
      getBudgetSplit: vi.fn().mockResolvedValue({
        income: { amount: "5000.00", currency: "BRL" },
        available: { amount: "5000.00", currency: "BRL" },
        split: null,
      }),
      getExpenseSuggestions: vi.fn().mockResolvedValue({ asOf: "2026-11-27T12:00:00-03:00", items: [] }),
      downloadReport: vi.fn(),
      projectBalance: vi.fn().mockResolvedValue({
        savedAmount: "3000.00",
        baseline: { monthlySurplus: "1416.66", freeAfterContributions: "1416.66", balance12: "19999.92", balance24: "36999.84", goals: [] },
        scenario: { monthlySurplus: "1416.66", freeAfterContributions: "1416.66", balance12: "19999.92", balance24: "36999.84", goals: [] },
      }),
      listAlerts: vi.fn().mockResolvedValue({ items: [] }),
      dismissAlert: vi.fn().mockResolvedValue(undefined),
      listPendingOccurrences: vi.fn().mockResolvedValue({ current: [], overdue: [] }),
      getMonthClosing: vi.fn().mockResolvedValue({
        month: "2026-10",
        pending: false,
        summary: { income: "0.00", expenses: "0.00", applied: "0.00", netBalance: "0.00" },
        signals: [],
        overruns: [],
      }),
    }),
  };
});

afterEach(() => {
  cleanup();
  localStorage.clear();
  searchParams.view = null;
  authClient.request.mockReset();
});

async function expectNoAxeViolations() {
  const result = await axe.run(document.body, {
    rules: {
      // JSDOM não calcula contraste; ele é validado no navegador real.
      "color-contrast": { enabled: false },
    },
  });
  expect(result.violations).toEqual([]);
}

function renderInTheme(ui: React.ReactNode, theme: ThemePreference) {
  localStorage.setItem(THEME_STORAGE_KEY, theme);
  return render(<ThemeProvider>{ui}</ThemeProvider>);
}

describe.each<ThemePreference>(["light", "dark"])("acessibilidade no tema %s", (theme) => {
  it("não introduz violações estruturais na autenticação", async () => {
    renderInTheme(<AuthScreen onLogin={vi.fn()} onRegister={vi.fn()} />, theme);
    await expectNoAxeViolations();
  });

  it("não introduz violações estruturais na Visão geral", async () => {
    renderInTheme(<Dashboard email="ana@example.com" onLogout={vi.fn()} />, theme);
    await waitFor(
      () => expect(document.querySelector("h1")?.textContent).toContain("Visão geral"),
      { timeout: 10_000 },
    );
    await expectNoAxeViolations();
  }, 15_000);

  it("não introduz violações estruturais em Verbas", async () => {
    renderInTheme(<VerbasPage email="ana@example.com" onLogout={vi.fn()} />, theme);
    await waitFor(() => expect(document.querySelector("h1")?.textContent).toContain("Verbas"));
    await expectNoAxeViolations();
  });

  it("não introduz violações estruturais nos três passos de Dividir minha renda", async () => {
    renderInTheme(<BudgetSplitPage email="ana@example.com" onLogout={vi.fn()} />, theme);
    const model = await screen.findByRole("button", { name: /60\/20\/10\/10/ });
    await expectNoAxeViolations();
    fireEvent.click(model);
    await expectNoAxeViolations();
    fireEvent.click(screen.getByRole("button", { name: "Revisar verbas" }));
    await expectNoAxeViolations();
  });

  it("não introduz violações estruturais no formulário de viagem", async () => {
    renderInTheme(<VerbasPage email="ana@example.com" onLogout={vi.fn()} />, theme);
    fireEvent.click(await screen.findByRole("button", { name: /(Criar|Nova) viagem/ }));
    await waitFor(() => expect(screen.getByRole("dialog", { name: /Nova viagem/ })).toBeDefined());
    await expectNoAxeViolations();
  });

  it("não introduz violações estruturais no Histórico", async () => {
    renderInTheme(<HistoryPage email="ana@example.com" onLogout={vi.fn()} />, theme);
    await waitFor(() => expect(document.querySelector("h1")?.textContent).toContain("Histórico"));
    await expectNoAxeViolations();
  });

  it("não introduz violações estruturais na Linha do tempo do Histórico", async () => {
    searchParams.view = "timeline";
    renderInTheme(<HistoryPage email="ana@example.com" onLogout={vi.fn()} />, theme);
    await waitFor(() => expect(document.body.textContent).toContain("Gasto editado"));
    await expectNoAxeViolations();
  });

  it("não introduz violações estruturais em Relatórios", async () => {
    renderInTheme(<ReportsPage email="ana@example.com" onLogout={vi.fn()} />, theme);
    await waitFor(() => expect(document.querySelector("h1")?.textContent).toContain("Relatórios"));
    await expectNoAxeViolations();
  });

  it("não introduz violações estruturais em Autorizar agente", async () => {
    const agents = {
      apiBaseUrl: "https://gastos.example.com",
      agentPairing: vi.fn().mockResolvedValue({
        label: "Cursor em notebook",
        requestedAt: new Date().toISOString(),
        expiresAt: new Date(Date.now() + 600_000).toISOString(),
      }),
      agentSessions: vi.fn().mockResolvedValue([
        { id: "s1", label: "Cursor", createdAt: "2026-12-12T10:00:00Z", lastUsedAt: "2026-12-20T09:00:00Z" },
      ]),
    } as unknown as AuthClient;
    renderInTheme(<AgentsPage client={agents} email="ana@example.com" initialCode="ABCD-2345" onLogout={vi.fn()} />, theme);
    await waitFor(() => expect(document.body.textContent).toContain("Cursor em notebook"));
    await waitFor(() => expect(document.body.textContent).toContain("Agentes conectados (1)"));
    await expectNoAxeViolations();
  });

  it("não introduz violações estruturais na simulação de cenários", async () => {
    renderInTheme(<BalanceSimulation envelopes={[{ ...envelope, purpose: "LIMIT", role: "OWNER" } as never]} />, theme);
    await waitFor(() => expect(document.body.textContent).toContain("19.999,92"));
    await expectNoAxeViolations();
  });

  it("não introduz violações estruturais no bottom sheet Mais", async () => {
    vi.stubGlobal("matchMedia", (query: string) => ({
      matches: query === "(max-width: 64rem)",
      addEventListener() {},
      removeEventListener() {},
    }));
    renderInTheme(
      <AppShell current="overview" email="ana@example.com" onLogout={vi.fn()}>
        <h1>Visão geral</h1>
      </AppShell>,
      theme,
    );
    fireEvent.click(screen.getByRole("button", { name: "Mais destinos" }));
    await waitFor(() => expect(screen.getByRole("dialog", { name: "Mais" })).toBeDefined());
    await expectNoAxeViolations();
    vi.unstubAllGlobals();
  });

  it("não introduz violações estruturais em Módulos opcionais", async () => {
    renderInTheme(<OptionalModulesSection />, theme);
    await waitFor(() => expect(screen.getByRole("region", { name: "Módulos opcionais" })).toBeDefined());
    await expectNoAxeViolations();
  });

  it("não introduz violações estruturais no aviso de módulo oculto", async () => {
    renderInTheme(<HiddenModuleNotice module="carteira" />, theme);
    await waitFor(() => expect(screen.getByRole("button", { name: "Mostrar no menu" })).toBeDefined());
    await expectNoAxeViolations();
  });
});
