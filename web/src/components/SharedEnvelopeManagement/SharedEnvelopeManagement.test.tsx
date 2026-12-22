import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ApiClient } from "../../lib/api";
import { SharedEnvelopeManagement } from "./SharedEnvelopeManagement";

afterEach(cleanup);

describe("SharedEnvelopeManagement", () => {
  it("view=approvals mostra só a fila de aprovações, com os e-mails de quem pediu", async () => {
    const client = {
      listParticipants: vi.fn().mockResolvedValue({ items: [{ userId: "u2", email: "b@example.com", addedAt: "x" }] }),
      listApprovals: vi.fn().mockResolvedValue({ items: [{
        id: "p1", requesterId: "u2", amount: { amount: "250.00", currency: "BRL" }, occurredAt: "2026-09-10", description: "Compra",
        status: "PENDING",
      }] }),
      getSharingRules: vi.fn(),
    } as unknown as ApiClient;

    render(<SharedEnvelopeManagement client={client} envelopeId="e1" isOwner currentUserId="me" view="approvals" />);

    expect(await screen.findByText(/b@example.com/)).toBeDefined();
    expect(client.getSharingRules).not.toHaveBeenCalled();
    expect(screen.queryByText("Minha renda")).toBeNull();
  });
});
