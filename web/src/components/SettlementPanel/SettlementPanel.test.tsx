import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ApiClient } from "../../lib/api";
import { SettlementPanel } from "./SettlementPanel";

afterEach(cleanup);

const names = { u1: "A", u2: "B" };
const settlement = {
  balances: [
    { userId: "u1", paid: "300.00", fairShare: "200.00", balance: "100.00" },
    { userId: "u2", paid: "100.00", fairShare: "200.00", balance: "-100.00" },
  ],
  transfers: [{ from: "u2", to: "u1", amount: "100.00" }],
};

function clientWith() {
  return {
    getSettlement: vi.fn().mockResolvedValue(settlement),
    registerSettlementPayment: vi.fn().mockResolvedValue({}),
  } as unknown as ApiClient;
}

function renderPanel(client: ApiClient, currentUserId: string) {
  render(
    <SettlementPanel client={client} envelopeId="e1" from="2026-09-01" to="2026-09-30"
      names={names} currentUserId={currentUserId} />,
  );
}

describe("SettlementPanel", () => {
  it("mostra 'B deve R$ 100,00 a A' e a ação de registrar recebimento ao credor", async () => {
    const client = clientWith();
    renderPanel(client, "u1");

    expect(await screen.findByText(/B deve R\$\s100,00 a A/)).toBeDefined();
    fireEvent.click(screen.getByRole("button", { name: /Registrar recebimento/ }));

    await waitFor(() =>
      expect(client.registerSettlementPayment).toHaveBeenCalledWith("e1", { payerId: "u2", amount: "100.00" }),
    );
  });

  it("o devedor vê o acerto mas não a ação de registrar recebimento", async () => {
    renderPanel(clientWith(), "u2");

    await screen.findByText(/B deve R\$\s100,00 a A/);
    expect(screen.queryByRole("button", { name: /Registrar recebimento/ })).toBeNull();
  });

  it("sem dívidas mostra que está tudo acertado", async () => {
    const client = {
      getSettlement: vi.fn().mockResolvedValue({ balances: [], transfers: [] }),
    } as unknown as ApiClient;
    renderPanel(client, "u1");

    expect(await screen.findByText(/Tudo acertado/)).toBeDefined();
  });

  it("em viagem, mostra a dívida em euro e registra o recebimento sem período", async () => {
    const client = {
      getSettlement: vi.fn().mockResolvedValue({
        currency: "EUR", balances: [], transfers: [{ from: "u2", to: "u1", amount: "50.00" }],
      }),
      registerSettlementPayment: vi.fn().mockResolvedValue({}),
    } as unknown as ApiClient;
    render(<SettlementPanel client={client} envelopeId="e1" names={names} currentUserId="u1" />);

    expect(await screen.findByText(/B deve €\s50,00 a A/)).toBeDefined();
    expect(vi.mocked(client.getSettlement).mock.calls[0].slice(1).filter(Boolean)).toEqual([]);
    fireEvent.click(screen.getByRole("button", { name: /Registrar recebimento/ }));

    await waitFor(() =>
      expect(client.registerSettlementPayment).toHaveBeenCalledWith("e1", { payerId: "u2", amount: "50.00" }),
    );
  });

  it("viagem sem dívidas não fala em período", async () => {
    const client = {
      getSettlement: vi.fn().mockResolvedValue({ currency: "EUR", balances: [], transfers: [] }),
    } as unknown as ApiClient;
    render(<SettlementPanel client={client} envelopeId="e1" names={names} currentUserId="u1" />);

    expect((await screen.findByText(/Tudo acertado/)).textContent).not.toMatch(/período/);
  });
});
