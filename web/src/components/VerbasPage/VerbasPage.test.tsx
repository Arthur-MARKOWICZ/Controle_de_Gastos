import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { ToastProvider } from "../ui/ToastProvider";
import { VerbasPage } from "./VerbasPage";

const deleteHistoryEntry = vi.hoisted(() => vi.fn());

const envelopesHook = vi.hoisted(() => ({
  envelopes: [] as Array<{
    id: string;
    name: string;
    purpose: string;
    baseAmount: { amount: string; currency: string };
    available: { amount: string; currency: string };
    isNegative: boolean;
    role: string;
    createdAt: string;
    archivedAt: null;
    version: number;
  }>,
  loading: false,
  error: null as string | null,
  refresh: vi.fn(),
  setEnvelopes: vi.fn(),
}));

const ledgerHook = vi.hoisted(() => ({
  summary: null as {
    income: { amount: string; currency: string; effectiveFrom: string; changedAt: string };
    allocated: { amount: string; currency: string };
    unallocated: { amount: string; currency: string };
    usagePct: number;
    envelopes: Array<{
      id: string;
      name: string;
      purpose: string;
      baseAmount: { amount: string; currency: string };
      available: { amount: string; currency: string };
      isNegative: boolean;
      role: string;
      createdAt: string;
      archivedAt: null;
      version: number;
    }>;
  } | null,
  loading: false,
  error: null as string | null,
  refresh: vi.fn(),
  setSummary: vi.fn(),
}));

function listEnvelopes() {
  return [
    { id: "1", name: "Combustível", purpose: "LIMIT", baseAmount: { amount: "400.00", currency: "BRL" }, available: { amount: "400.00", currency: "BRL" }, isNegative: false, role: "OWNER", wealthAllocation: false, createdAt: new Date().toISOString(), archivedAt: null, version: 0 },
    { id: "2", name: "Aluguel", purpose: "FIXED", baseAmount: { amount: "1500.00", currency: "BRL" }, available: { amount: "1500.00", currency: "BRL" }, isNegative: false, role: "OWNER", wealthAllocation: false, createdAt: new Date().toISOString(), archivedAt: null, version: 0 },
    { id: "3", name: "Investimentos", purpose: "GOAL", baseAmount: { amount: "2000.00", currency: "BRL" }, available: { amount: "2000.00", currency: "BRL" }, isNegative: false, role: "OWNER", wealthAllocation: false, createdAt: new Date().toISOString(), archivedAt: null, version: 0 },
    { id: "4", name: "Lazer", purpose: "LIMIT", baseAmount: { amount: "300.00", currency: "BRL" }, available: { amount: "300.00", currency: "BRL" }, isNegative: true, role: "OWNER", wealthAllocation: false, createdAt: new Date().toISOString(), archivedAt: null, version: 0 },
  ];
}

function summaryEnvelopes() {
  return [
    { id: "1", name: "Combustível", purpose: "LIMIT", baseAmount: { amount: "400.00", currency: "BRL" }, available: { amount: "240.00", currency: "BRL" }, isNegative: false, role: "OWNER", wealthAllocation: false, createdAt: new Date().toISOString(), archivedAt: null, version: 0 },
    { id: "2", name: "Aluguel", purpose: "FIXED", baseAmount: { amount: "1500.00", currency: "BRL" }, available: { amount: "0.00", currency: "BRL" }, isNegative: false, role: "OWNER", wealthAllocation: false, createdAt: new Date().toISOString(), archivedAt: null, version: 0 },
    { id: "3", name: "Investimentos", purpose: "GOAL", baseAmount: { amount: "2000.00", currency: "BRL" }, available: { amount: "1200.00", currency: "BRL" }, isNegative: false, role: "OWNER", wealthAllocation: false, createdAt: new Date().toISOString(), archivedAt: null, version: 0 },
    { id: "4", name: "Lazer", purpose: "LIMIT", baseAmount: { amount: "300.00", currency: "BRL" }, available: { amount: "-50.00", currency: "BRL" }, isNegative: true, role: "OWNER", wealthAllocation: false, createdAt: new Date().toISOString(), archivedAt: null, version: 0 },
  ];
}

function happyLedgerSummary() {
  return {
    income: { amount: "5000.00", currency: "BRL", effectiveFrom: "2026-08", changedAt: new Date().toISOString() },
    allocated: { amount: "4200.00", currency: "BRL" },
    unallocated: { amount: "800.00", currency: "BRL" },
    usagePct: 84,
    envelopes: summaryEnvelopes(),
  };
}

function resetHooks() {
  envelopesHook.envelopes = listEnvelopes();
  envelopesHook.loading = false;
  envelopesHook.error = null;
  envelopesHook.refresh = vi.fn();
  envelopesHook.setEnvelopes = vi.fn();
  ledgerHook.summary = happyLedgerSummary();
  ledgerHook.loading = false;
  ledgerHook.error = null;
  ledgerHook.refresh = vi.fn();
  ledgerHook.setSummary = vi.fn();
}

beforeAll(() => {
  HTMLDialogElement.prototype.showModal = vi.fn(function (this: HTMLDialogElement) {
    this.open = true;
  });
  HTMLDialogElement.prototype.close = vi.fn(function (this: HTMLDialogElement) {
    this.open = false;
  });
});

vi.mock("next/navigation", () => ({
  useSearchParams: () => ({ get: () => null }),
  useRouter: () => ({ push: vi.fn() }),
}));

vi.mock("../../auth/auth-context", () => ({
  useAuth: () => ({ client: { request: vi.fn(() => Promise.resolve({ ok: true, json: () => Promise.resolve([]), status: 200 })) }, state: "authenticated" }),
}));

vi.mock("../../lib/api", async (importOriginal) => {
  const original = await importOriginal<typeof import("../../lib/api")>();
  return {
    ...original,
    createApiClient: () => ({
      archiveEnvelope: vi.fn().mockResolvedValue(undefined),
      listAlerts: vi.fn().mockResolvedValue({ items: [] }),
      dismissAlert: vi.fn().mockResolvedValue(undefined),
      deleteHistoryEntry,
    }),
  };
});

vi.mock("../ExpenseForm/ExpenseForm", async (importOriginal) => {
  const original = await importOriginal<typeof import("../ExpenseForm/ExpenseForm")>();
  return {
    ...original,
    ExpenseForm: ({
      onSuccess,
    }: {
      onSuccess(result: { entryId: string; targetJustReached: boolean; balanceAfter: string | null }): void;
    }) => (
      <form aria-label="Formulário de gasto">
        <button
          type="button"
          onClick={() => onSuccess({ entryId: "entry-1", targetJustReached: false, balanceAfter: null })}
        >
          Confirmar gasto mock
        </button>
      </form>
    ),
  };
});

vi.mock("../../hooks/useEnvelopes", () => ({
  useEnvelopes: () => envelopesHook,
}));

vi.mock("../../hooks/useLedgerSummary", () => ({
  useLedgerSummary: () => ledgerHook,
}));

vi.mock("../../hooks/useLimitSpendingPace", () => ({
  useLimitSpendingPace: () => ({ byEnvelopeId: {}, refresh: vi.fn() }),
}));

function renderPage() {
  return render(
    <ToastProvider>
      <VerbasPage email="pessoa@example.com" onLogout={vi.fn()} />
    </ToastProvider>,
  );
}

beforeEach(() => {
  resetHooks();
  deleteHistoryEntry.mockReset();
});

afterEach(cleanup);

describe("VerbasPage", () => {
  it("mantém limites e compromissos no orçamento mensal", () => {
    renderPage();
    expect(screen.getByRole("heading", { level: 1, name: "Verbas" })).toBeDefined();
    expect(screen.getByRole("heading", { level: 2, name: /Limite de gasto/ })).toBeDefined();
    expect(screen.getByRole("heading", { level: 2, name: /Compromisso fixo/ })).toBeDefined();
  });

  it("expõe barra de progresso acessível para cada verba", () => {
    renderPage();
    expect(screen.getAllByRole("progressbar")).toHaveLength(3);
    // LIMIT enche conforme o mês é gasto: 60% disponível = 40% usado
    expect(screen.getByRole("progressbar", { name: "Progresso de Combustível" }).getAttribute("value")).toBe("40");
  });

  it("usa o verbo Encerrar no card e na confirmação, e diz que o histórico fica", () => {
    renderPage();

    fireEvent.click(screen.getByLabelText("Mais ações de Combustível"));
    fireEvent.click(screen.getByRole("menuitem", { name: "Encerrar Combustível" }));

    const dialog = screen.getByRole("dialog", { name: "Encerrar Combustível?" });
    expect(within(dialog).getByRole("button", { name: "Encerrar" })).toBeDefined();
    expect(within(dialog).getByText(/continuam no histórico/)).toBeDefined();
    expect(screen.queryByRole("menuitem", { name: /Arquivar/ })).toBeNull();
  });

  it("mostra alerta para verbas negativas e faixa não alocado", () => {
    renderPage();
    expect(screen.getAllByRole("alert").length).toBeGreaterThan(0);
    expect(screen.getAllByText(/Não alocado/).length).toBeGreaterThan(0);
  });

  it("expõe tabs filtráveis e busca", () => {
    renderPage();
    expect(screen.getByRole("tab", { name: /Todas/ })).toBeDefined();
    expect(screen.getByLabelText(/Buscar verba/)).toBeDefined();
  });

  it("abre o formulário de compromisso fixo já com a natureza FIXED", () => {
    renderPage();

    fireEvent.click(screen.getByRole("button", { name: /Criar compromisso fixo/i }));
    const dialog = screen.getByRole("dialog", { name: "Nova verba" });
    expect(within(dialog).getByLabelText("Natureza")).toHaveProperty("value", "FIXED");
    expect(within(dialog).queryByRole("option", { name: "Meta de aporte" })).toBeNull();
  });

  it("não mostra saldo de GET /envelopes quando o resumo do ledger não está disponível", () => {
    ledgerHook.summary = null;
    ledgerHook.error = null;

    renderPage();

    expect(screen.queryByRole("heading", { name: "Combustível" })).toBeNull();
    expect(screen.queryByRole("heading", { name: "Lazer" })).toBeNull();
    expect(screen.queryByText(/R\$\s*400,00 disponíveis/)).toBeNull();
    expect(screen.queryByRole("button", { name: "Registrar gasto em Combustível" })).toBeNull();
  });

  it("não mostra saldo de GET /envelopes quando o resumo do ledger falha", () => {
    ledgerHook.summary = null;
    ledgerHook.error = "Não foi possível carregar o resumo";

    renderPage();

    expect(screen.getByText("Não foi possível carregar o resumo")).toBeDefined();
    expect(screen.queryByRole("heading", { name: "Combustível" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Registrar gasto em Combustível" })).toBeNull();
  });

  it("ao registrar gasto mostra toast com Desfazer e remove o lançamento", async () => {
    deleteHistoryEntry.mockResolvedValueOnce(undefined);
    renderPage();

    fireEvent.click(screen.getByRole("button", { name: "Registrar gasto em Combustível" }));
    fireEvent.click(screen.getByRole("button", { name: "Confirmar gasto mock" }));

    expect(await screen.findByRole("button", { name: "Desfazer" })).toBeDefined();
    expect(screen.getAllByText(/Gasto registrado em "Combustível"/).length).toBeGreaterThan(0);

    fireEvent.click(screen.getByRole("button", { name: "Desfazer" }));
    await waitFor(() => expect(deleteHistoryEntry).toHaveBeenCalledWith("entry-1"));
    expect(await screen.findByText("Lançamento desfeito.")).toBeDefined();
  });
});

const businessState = vi.hoisted(() => ({ profile: null as null | { type: "MEI"; budgetMode: "SEPARATE" } }));

vi.mock("../../hooks/useBusinessProfile", () => ({
  useBusinessProfile: () => ({ profile: businessState.profile, loading: false }),
}));

const modulesState = vi.hoisted(() => ({
  modules: { carteira: false, business: false, agents: false },
}));

vi.mock("../../hooks/optional-modules", () => ({
  useOptionalModules: () => ({
    modules: modulesState.modules,
    loading: false,
    error: null,
    refresh: vi.fn(),
    save: vi.fn(),
  }),
}));

describe("VerbasPage: filtro Pessoal/Negócio", () => {
  afterEach(() => {
    businessState.profile = null;
    modulesState.modules = { carteira: false, business: false, agents: false };
  });

  it("sem perfil não há filtro", () => {
    renderPage();

    expect(screen.queryByRole("tab", { name: /Negócio/ })).toBeNull();
  });

  it("com perfil filtra as verbas pelo contexto", () => {
    businessState.profile = { type: "MEI", budgetMode: "SEPARATE" };
    modulesState.modules = { carteira: false, business: true, agents: false };
    ledgerHook.summary!.envelopes = summaryEnvelopes().map((e) => ({
      ...e, context: e.id === "1" ? "BUSINESS" : "PERSONAL",
    }));
    renderPage();

    fireEvent.click(screen.getByRole("tab", { name: /Negócio/ }));

    expect(screen.getByRole("progressbar", { name: "Progresso de Combustível" })).toBeDefined();
    expect(screen.queryByRole("progressbar", { name: "Progresso de Aluguel" })).toBeNull();

    fireEvent.click(screen.getByRole("tab", { name: /Pessoal/ }));
    expect(screen.queryByRole("progressbar", { name: "Progresso de Combustível" })).toBeNull();
    expect(screen.getByRole("progressbar", { name: "Progresso de Aluguel" })).toBeDefined();
  });
});

describe("VerbasPage: totais seguem o modo do dono", () => {
  it("participante sem perfil não soma a verba que a API marca como fora do orçamento pessoal", () => {
    ledgerHook.summary!.envelopes = summaryEnvelopes().map((e) => ({
      ...e, role: "PARTICIPANT", context: e.id === "1" ? "BUSINESS" : "PERSONAL", countsInPersonalBudget: e.id !== "1",
    }));
    renderPage();

    const limit = screen.getByRole("region", { name: /Limite de gasto/ });
    // Só "Lazer" (300,00) entra; "Combustível" (400,00) continua listada.
    expect(limit.textContent).toMatch(/de R\$\s*300,00 · 2 verbas/);
    expect(screen.getByRole("progressbar", { name: "Progresso de Combustível" })).toBeDefined();
  });
});

describe("VerbasPage: compartilhadas e glossário", () => {
  it("abre o glossário pelo cabeçalho", () => {
    renderPage();
    fireEvent.click(screen.getByRole("button", { name: "Ver glossário de verbas" }));
    expect(screen.getByRole("dialog", { name: "Glossário de verbas" })).toBeDefined();
  });

  it("empty state educativo quando não há verba compartilhada", () => {
    renderPage();
    fireEvent.click(screen.getByRole("button", { name: "Compartilhadas (0)" }));
    expect(screen.getByText("Nenhuma verba compartilhada neste mês.")).toBeDefined();
    fireEvent.click(screen.getByRole("button", { name: "Ver todas as verbas" }));
    expect(screen.queryByText("Nenhuma verba compartilhada neste mês.")).toBeNull();
  });

  it("combina compartilhadas com a busca e oferece limpar filtros", () => {
    ledgerHook.summary!.envelopes = summaryEnvelopes().map((e) => ({
      ...e, shared: e.id === "1",
    }));
    renderPage();
    fireEvent.click(screen.getByRole("button", { name: "Compartilhadas (1)" }));
    fireEvent.change(screen.getByLabelText("Buscar verba por nome"), { target: { value: "aluguel" } });
    expect(screen.getByText("Nenhuma verba compartilhada corresponde aos filtros atuais.")).toBeDefined();
    fireEvent.click(screen.getByRole("button", { name: "Limpar filtros" }));
    expect(screen.getByRole("progressbar", { name: "Progresso de Combustível" })).toBeDefined();
  });
});

describe("VerbasPage: dividir minha renda", () => {
  beforeEach(resetHooks);
  afterEach(cleanup);

  it.each(["com", "sem"])("oferece a divisão de renda %s verbas", (mode) => {
    if (mode === "sem") {
      envelopesHook.envelopes = [];
      ledgerHook.summary = { ...happyLedgerSummary(), envelopes: [] };
    }
    render(<ToastProvider><VerbasPage email="ana@example.com" onLogout={vi.fn()} /></ToastProvider>);

    expect(screen.getByRole("link", { name: "Dividir minha renda" }).getAttribute("href")).toBe("/verbas/dividir");
  });
});
