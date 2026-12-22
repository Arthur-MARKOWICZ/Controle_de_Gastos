import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { EnvelopeDTO } from "../../lib/api";
import { BalanceSimulation } from "./BalanceSimulation";

const request = vi.hoisted(() => vi.fn());
const client = vi.hoisted(() => ({ request }));

vi.mock("../../auth/auth-context", () => ({ useAuth: () => ({ client }) }));

const brl = (amount: string) => ({ amount, currency: "BRL" as const });

function envelope(id: string, name: string, purpose: EnvelopeDTO["purpose"], role: EnvelopeDTO["role"] = "OWNER"): EnvelopeDTO {
  return {
    id, ownerId: "o", name, purpose, baseAmount: brl("1500.00"), targetAmount: null, targetReachedAt: null,
    available: brl("0.00"), isNegative: false, role, wealthAllocation: false, createdAt: "2026-09-01T00:00:00Z",
    archivedAt: null, version: 0,
  };
}

const envelopes = [
  envelope("m", "Mercado", "LIMIT"),
  envelope("v", "Viagem", "SAVINGS_TARGET"),
  envelope("c", "Casa", "FIXED", "PARTICIPANT"),
  { ...envelope("s", "Sem categoria", "LIMIT"), system: true },
];

function scenario(surplus: string, balance12: string, balance24: string, reachMonth: string | null) {
  return {
    monthlySurplus: surplus, freeAfterContributions: surplus, balance12, balance24,
    goals: [{ envelopeId: "v", name: "Viagem", monthlyContribution: "250.00", balance12: "6000.00", balance24: "9000.00", reachMonth }],
  };
}

const base = scenario("1416.66", "19999.92", "36999.84", "2027-11");
const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
const projection = (simulated = base) => json(200, { savedAmount: "3000.00", baseline: base, scenario: simulated });

beforeEach(() => {
  request.mockReset();
});
afterEach(cleanup);

describe("BalanceSimulation", () => {
  it("avisa que é projeção e rotula apenas as verbas próprias ajustáveis", async () => {
    request.mockResolvedValueOnce(projection());
    render(<BalanceSimulation envelopes={envelopes} />);

    expect(await screen.findByLabelText("Corte mensal em Mercado")).toBeDefined();
    expect(screen.getByLabelText("Aporte adicional em Viagem")).toBeDefined();
    expect(screen.queryByLabelText("Corte mensal em Casa")).toBeNull();
    expect(screen.queryByLabelText("Corte mensal em Sem categoria")).toBeNull();
    expect(screen.getByText(/projeção com base nos dados de hoje.*não.*promessa.*recomendação financeira/i)).toBeDefined();
  });

  it("envia corte e aporte e compara atual e simulado em 12 e 24 meses", async () => {
    request.mockResolvedValueOnce(projection());
    request.mockResolvedValueOnce(projection(scenario("1616.66", "22399.92", "41799.84", "2027-05")));
    render(<BalanceSimulation envelopes={envelopes} />);

    fireEvent.change(await screen.findByLabelText("Corte mensal em Mercado"), { target: { value: "20000" } });
    fireEvent.change(screen.getByLabelText("Aporte adicional em Viagem"), { target: { value: "25000" } });
    fireEvent.click(screen.getByRole("button", { name: "Simular" }));

    await waitFor(() => expect(document.body.textContent).toMatch(/R\$\s*22\.399,92/));
    const text = document.body.textContent;
    expect(text).toMatch(/R\$\s*19\.999,92/);
    expect(text).toMatch(/R\$\s*36\.999,84/);
    expect(text).toMatch(/R\$\s*41\.799,84/);
    expect(text).toContain("novembro de 2027");
    expect(text).toContain("maio de 2027");
    expect(request.mock.calls[1][0]).toBe("/api/v1/projections");
    expect(JSON.parse(request.mock.calls[1][1].body)).toEqual({
      cuts: [{ envelopeId: "m", amount: "200.00" }],
      extraContributions: [{ envelopeId: "v", amount: "250.00" }],
    });
  });

  it("mostra carregamento enquanto a API não responde", () => {
    request.mockReturnValueOnce(new Promise(() => undefined));
    render(<BalanceSimulation envelopes={envelopes} />);

    expect(screen.getByRole("status").textContent).toMatch(/carregando/i);
  });

  it("sem renda pede para informá-la e não mostra valores", async () => {
    request.mockResolvedValueOnce(json(409, { status: 409, code: "projection.income_required", detail: "Informe a renda", title: "x" }));
    render(<BalanceSimulation envelopes={envelopes} />);

    expect(await screen.findByText(/informe (a )?sua renda/i)).toBeDefined();
    expect(document.body.textContent).not.toMatch(/R\$/);
    expect(screen.queryByRole("button", { name: "Simular" })).toBeNull();
  });

  it("erro tem estado próprio e permite tentar de novo", async () => {
    request.mockRejectedValueOnce(new TypeError("Failed to fetch"));
    request.mockResolvedValueOnce(projection());
    render(<BalanceSimulation envelopes={envelopes} />);

    fireEvent.click(await screen.findByRole("button", { name: "Tentar novamente" }));

    await waitFor(() => expect(document.body.textContent).toMatch(/R\$\s*19\.999,92/));
  });
});
