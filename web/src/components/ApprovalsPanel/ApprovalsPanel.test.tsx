import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ApiClient } from "../../lib/api";
import { ApprovalsPanel } from "./ApprovalsPanel";

afterEach(cleanup);

const pending = {
  id: "p1", requesterId: "u2", amount: { amount: "250.00", currency: "BRL" },
  description: "Mercado", occurredAt: "2026-09-10", status: "PENDING",
};

function clientWith() {
  return {
    listApprovals: vi.fn().mockResolvedValue({ items: [pending] }),
    approveExpense: vi.fn().mockResolvedValue({ ...pending, status: "APPROVED" }),
    rejectExpense: vi.fn().mockResolvedValue({ ...pending, status: "REJECTED" }),
  } as unknown as ApiClient;
}

describe("ApprovalsPanel", () => {
  it("dono aprova e o item sai da fila", async () => {
    const client = clientWith();
    render(<ApprovalsPanel client={client} envelopeId="e1" isOwner names={{ u2: "B" }} />);
    expect(await screen.findByText(/R\$\s250,00/)).toBeDefined();

    fireEvent.click(screen.getByRole("button", { name: "Aprovar" }));

    await waitFor(() => expect(client.approveExpense).toHaveBeenCalledWith("e1", "p1"));
    await waitFor(() => expect(screen.queryByText(/R\$\s250,00/)).toBeNull());
  });

  it("dono rejeita", async () => {
    const client = clientWith();
    render(<ApprovalsPanel client={client} envelopeId="e1" isOwner names={{ u2: "B" }} />);
    await screen.findByText(/R\$\s250,00/);

    fireEvent.click(screen.getByRole("button", { name: "Rejeitar" }));

    await waitFor(() => expect(client.rejectExpense).toHaveBeenCalledWith("e1", "p1"));
  });

  it("solicitante vê os próprios pendentes sem botões de decisão", async () => {
    render(<ApprovalsPanel client={clientWith()} envelopeId="e1" isOwner={false} names={{ u2: "B" }} />);

    await screen.findByText(/R\$\s250,00/);
    expect(screen.queryByRole("button", { name: "Aprovar" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Rejeitar" })).toBeNull();
  });

  it("mostra a pendência na moeda da viagem", async () => {
    const client = {
      listApprovals: vi.fn().mockResolvedValue({ items: [{ ...pending, amount: { amount: "150.00", currency: "EUR" } }] }),
    } as unknown as ApiClient;
    render(<ApprovalsPanel client={client} envelopeId="e1" isOwner names={{ u2: "B" }} />);

    expect(await screen.findByText(/€\s150,00/)).toBeDefined();
    expect(screen.queryByText(/R\$/)).toBeNull();
  });
});
