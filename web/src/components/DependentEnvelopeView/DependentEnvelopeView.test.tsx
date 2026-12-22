import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ApiClient } from "../../lib/api";
import { DependentEnvelopeView } from "./DependentEnvelopeView";

// Spec ui-web/shared-envelope-management: cenário "Dependente".
afterEach(cleanup);

describe("DependentEnvelopeView", () => {
  it("mostra só os próprios lançamentos, os pendentes e o formulário de gasto", async () => {
    const client = {
      getEntries: vi.fn().mockResolvedValue({
        items: [{ id: "l1", kind: "EXPENSE", amount: { amount: "30.00", currency: "BRL" }, occurredAt: "2026-09-10", description: "Lanche", authorId: "c" }],
        page: 0, size: 20, hasNext: false,
      }),
      listApprovals: vi.fn().mockResolvedValue({
        items: [{ id: "p1", requesterId: "c", amount: { amount: "90.00", currency: "BRL" }, description: "Jogo", occurredAt: "2026-09-11", status: "PENDING" }],
      }),
    } as unknown as ApiClient;

    render(<DependentEnvelopeView client={client} envelopeId="e1" envelopeName="Mesada" />);

    expect(await screen.findByText("Lanche")).toBeDefined();
    expect(screen.getByText("Jogo")).toBeDefined();
    expect(screen.getByRole("button", { name: /Registrar gasto/ })).toBeDefined();
    expect(screen.queryByText(/Participantes/)).toBeNull();
    expect(screen.queryByText(/Divisão/)).toBeNull();
    expect(screen.queryByText(/Acerto/)).toBeNull();
    expect(screen.queryByRole("button", { name: /Aportar/ })).toBeNull();
  });
});
