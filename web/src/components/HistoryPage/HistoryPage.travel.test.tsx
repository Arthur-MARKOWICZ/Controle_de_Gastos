import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { ToastProvider } from "../ui/ToastProvider";
import { HistoryPage } from "./HistoryPage";

// Spec ui-web/envelope-card: "Web history shows currency subtotals".

const money = (amount: string, currency = "BRL") => ({ amount, currency });
const api = vi.hoisted(() => ({
  getHistory: vi.fn(), getHistorySummary: vi.fn(), getEnvelopes: vi.fn(), getTimeline: vi.fn(),
  getExpenseSuggestions: vi.fn(), listEntryRevisions: vi.fn(), updateHistoryEntry: vi.fn(),
}));
const authClient = vi.hoisted(() => ({ request: vi.fn() }));

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn() }),
  useSearchParams: () => new URLSearchParams("from=2027-01-01&to=2027-02-28&author=ME"),
}));
vi.mock("../../auth/auth-context", () => ({ useAuth: () => ({ client: authClient }) }));
vi.mock("../../lib/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/api")>()),
  createApiClient: () => api,
}));

const trip = {
  id: "trip", name: "Europa", purpose: "TRAVEL", currency: "EUR", baseAmount: money("0.00", "EUR"),
  available: money("0.00", "EUR"), isNegative: false, role: "OWNER", wealthAllocation: false,
  createdAt: "2027-01-05T00:00:00Z", archivedAt: null, version: 0,
};
const market = { ...trip, id: "market", name: "Mercado", purpose: "LIMIT", currency: "BRL", baseAmount: money("400.00"), available: money("100.00") };

function historyItem(envelope: typeof trip, id: string, amount: { amount: string; currency: string }) {
  return {
    purpose: envelope.purpose, envelopeName: envelope.name, role: "OWNER",
    entry: { id, envelopeId: envelope.id, kind: "EXPENSE", amount, occurredAt: "2027-02-03", description: id, deletedAt: null },
  };
}

function load(foreign: { amount: string; currency: string }[], items = [historyItem(market, "Compras", money("1000.00"))]) {
  api.getHistory.mockResolvedValue({
    items, page: 0, size: 10, hasNext: false, matchedTotal: money("1000.00"), foreignTotals: foreign,
  });
  api.getHistorySummary.mockResolvedValue({
    income: money("5000.00"), expenses: money("1000.00"), applied: money("0.00"), netBalance: money("4000.00"),
    accumulatedBalance: money("2400.00"), monthlyTotals: [], purposeTotals: [], foreignTotals: foreign,
  });
  render(<ToastProvider><HistoryPage email="pessoa@example.com" onLogout={vi.fn()} /></ToastProvider>);
}

const pageText = () => document.body.textContent!.replace(/\s/g, " ");

beforeAll(() => {
  HTMLDialogElement.prototype.showModal = vi.fn(function (this: HTMLDialogElement) {
    this.open = true;
  });
  HTMLDialogElement.prototype.close = vi.fn(function (this: HTMLDialogElement) {
    this.open = false;
  });
});

beforeEach(() => {
  Object.values(api).forEach((mock) => mock.mockReset());
  api.getEnvelopes.mockResolvedValue([market, trip]);
  api.getTimeline.mockResolvedValue({ items: [], nextCursor: null });
  api.getExpenseSuggestions.mockResolvedValue({ asOf: "2027-02-10T12:00:00-03:00", items: [] });
  api.listEntryRevisions.mockResolvedValue({ items: [] });
});

afterEach(cleanup);

describe("HistoryPage com viagens", () => {
  it("mostra cada gasto na própria moeda e o subtotal em euro separado do total em reais", async () => {
    load([money("200.00", "EUR")], [
      historyItem(market, "Compras", money("1000.00")),
      historyItem(trip, "Hotel", money("150.00", "EUR")),
    ]);

    await waitFor(() => expect(pageText()).toContain("€ 150,00"));
    // Resumo do período e total dos resultados trazem o subtotal.
    expect(pageText().match(/€ 200,00/g)!.length).toBeGreaterThanOrEqual(2);
    expect(pageText()).toContain("R$ 1.000,00");
    expect(pageText()).not.toContain("1.200,00");
  });

  it("sem outra moeda não mostra nenhum subtotal extra", async () => {
    load([]);

    await waitFor(() => expect(pageText()).toContain("Total dos resultados"));
    expect(pageText()).not.toMatch(/[€£]|US\$/);
  });

  it("edita gasto de viagem na moeda dela, sem oferecer mover para verba em outra moeda", async () => {
    api.updateHistoryEntry.mockResolvedValue({});
    load([money("150.00", "EUR")], [historyItem(trip, "Hotel", money("150.00", "EUR"))]);
    fireEvent.click(await screen.findByRole("button", { name: "Editar" }));
    const dialog = screen.getByRole("dialog", { name: "Editar gasto" });
    const amount = within(dialog).getByLabelText(/^Valor/) as HTMLInputElement;
    expect(amount.labels![0].textContent).toContain("€");
    expect(within(dialog).queryByRole("option", { name: /Mercado/ })).toBeNull();

    fireEvent.change(amount, { target: { value: "16000" } });
    fireEvent.submit(amount.closest("form")!);

    await waitFor(() => expect(api.updateHistoryEntry).toHaveBeenCalled());
    expect(api.updateHistoryEntry.mock.calls[0]).toEqual(
      expect.arrayContaining(["Hotel", expect.objectContaining({ envelopeId: "trip", amount: money("160.00", "EUR") })]),
    );
  });
});
