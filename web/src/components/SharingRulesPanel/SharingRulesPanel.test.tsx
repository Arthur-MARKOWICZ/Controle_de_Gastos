import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, type ApiClient } from "../../lib/api";
import { SharingRulesPanel } from "./SharingRulesPanel";

// Spec ui-web/shared-envelope-management: "Owner manages sharing rules and profiles".
afterEach(cleanup);

const participants = [
  { userId: "u2", email: "b@example.com", addedAt: "2026-11-01T00:00:00Z", profile: "MEMBER", approvalLimit: null, monthlyAllowance: null },
];

function clientWith(overrides: Partial<Record<keyof ApiClient, unknown>> = {}) {
  return {
    getSharingRules: vi.fn().mockResolvedValue({ splitMode: "EQUAL", approvalThreshold: null }),
    updateSharingRules: vi.fn().mockImplementation(async (_id: string, body: unknown) => body),
    listParticipants: vi.fn().mockResolvedValue({ items: participants }),
    setParticipantProfile: vi.fn().mockImplementation(async (_e: string, _u: string, body: object) => ({ ...participants[0], ...body })),
    ...overrides,
  } as unknown as ApiClient;
}

describe("SharingRulesPanel", () => {
  it("dono altera o modo para proporcional, define limite e vê os valores confirmados", async () => {
    const client = clientWith();
    render(<SharingRulesPanel client={client} envelopeId="e1" isOwner />);
    await screen.findByLabelText(/Modo de divisão/);

    fireEvent.change(screen.getByLabelText(/Modo de divisão/), { target: { value: "INCOME_PROPORTIONAL" } });
    fireEvent.change(screen.getByLabelText(/Limite de aprovação/), { target: { value: "200,00" } });
    fireEvent.click(screen.getByRole("button", { name: "Salvar regras" }));

    await waitFor(() =>
      expect(client.updateSharingRules).toHaveBeenCalledWith("e1", {
        splitMode: "INCOME_PROPORTIONAL",
        approvalThreshold: "200.00",
      }),
    );
    expect((screen.getByLabelText(/Modo de divisão/) as HTMLSelectElement).value).toBe("INCOME_PROPORTIONAL");
  });

  it("dono define um participante como dependente com limite e mesada", async () => {
    const client = clientWith();
    render(<SharingRulesPanel client={client} envelopeId="e1" isOwner />);
    await screen.findByText("b@example.com");

    fireEvent.change(screen.getByLabelText(/Perfil de b@example.com/), { target: { value: "DEPENDENT" } });
    fireEvent.change(screen.getByLabelText(/Mesada de b@example.com/), { target: { value: "150,00" } });
    fireEvent.change(screen.getByLabelText(/Limite por lançamento de b@example.com/), { target: { value: "50,00" } });
    fireEvent.click(screen.getByRole("button", { name: "Salvar perfil de b@example.com" }));

    await waitFor(() =>
      expect(client.setParticipantProfile).toHaveBeenCalledWith("e1", "u2", {
        profile: "DEPENDENT",
        approvalLimit: "50.00",
        monthlyAllowance: "150.00",
      }),
    );
  });

  it("erro da API aparece com a mensagem retornada", async () => {
    const client = clientWith({
      updateSharingRules: vi.fn().mockRejectedValue(new ApiError(400, "INVALID_REQUEST", "Limite deve ser positivo.", "Inválido")),
    });
    render(<SharingRulesPanel client={client} envelopeId="e1" isOwner />);
    await screen.findByLabelText(/Modo de divisão/);

    fireEvent.click(screen.getByRole("button", { name: "Salvar regras" }));

    expect(await screen.findByText("Limite deve ser positivo.")).toBeDefined();
  });

  it("participante não vê controles de regras, perfil nem aprovação", () => {
    const client = clientWith();
    render(<SharingRulesPanel client={client} envelopeId="e1" isOwner={false} />);

    expect(screen.queryByLabelText(/Modo de divisão/)).toBeNull();
    expect(screen.queryByRole("button", { name: "Salvar regras" })).toBeNull();
    expect(client.listParticipants).not.toHaveBeenCalled();
  });
});
