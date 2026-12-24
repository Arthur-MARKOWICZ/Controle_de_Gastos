import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, type EnvelopeDTO } from "../../lib/api";
import { EnvelopeCard } from "./EnvelopeCard";

afterEach(cleanup);

const brl = (amount: string) => ({ amount, currency: "BRL" as const });
const envelope = (extra: Partial<EnvelopeDTO> = {}): EnvelopeDTO => ({
  id: "e1", ownerId: "o", name: "Estoque", purpose: "LIMIT", baseAmount: brl("500.00"), targetAmount: null,
  targetReachedAt: null, available: brl("500.00"), isNegative: false, role: "OWNER", wealthAllocation: false,
  createdAt: "2026-12-01T00:00:00Z", archivedAt: null, version: 0, context: "PERSONAL", ...extra,
});

function openMenu() {
  const trigger = screen.queryByRole("button", { name: "Mais ações de Estoque" });
  if (trigger) fireEvent.click(trigger);
}

describe("EnvelopeCard: contexto de verba existente", () => {
  it.each([
    ["PERSONAL", "Mover Estoque para Negócio"],
    ["BUSINESS", "Mover Estoque para Pessoal"],
  ] as const)("verba %s oferece a troca", async (context, name) => {
    const change = vi.fn().mockResolvedValue(undefined);
    render(<EnvelopeCard envelope={envelope({ context })} onChangeContext={change} />);

    openMenu();
    fireEvent.click(screen.getByRole("menuitem", { name }));

    await waitFor(() => expect(change).toHaveBeenCalledWith(expect.objectContaining({ id: "e1" })));
  });

  it.each([
    ["participante", { role: "PARTICIPANT" as const }],
    ["Sem categoria", { system: true }],
  ])("%s não vê a opção", (_, extra) => {
    render(<EnvelopeCard envelope={envelope(extra)} onChangeContext={vi.fn()} onArchive={vi.fn()} />);

    openMenu();

    expect(screen.queryByRole("menuitem", { name: /Mover/ })).toBeNull();
  });

  it("sem perfil não há opção", () => {
    render(<EnvelopeCard envelope={envelope()} onArchive={vi.fn()} />);

    openMenu();

    expect(screen.queryByRole("menuitem", { name: /Mover/ })).toBeNull();
  });

  it.each([
    [new ApiError(409, "BUSINESS_PROFILE_REQUIRED", "Ative o perfil de negócio antes", "x"), /Ative o perfil de negócio/],
    [new ApiError(400, "allocation.exceeds_income", "Alocação excede a renda", "x", { excess: "200.00" }),
      /renda.*200,00/i],
  ])("mostra o erro da API", async (error, text) => {
    render(<EnvelopeCard envelope={envelope({ context: "BUSINESS" })} onChangeContext={vi.fn().mockRejectedValue(error)} />);

    openMenu();
    fireEvent.click(screen.getByRole("menuitem", { name: "Mover Estoque para Pessoal" }));

    expect((await screen.findByRole("alert")).textContent).toMatch(text);
  });
});
