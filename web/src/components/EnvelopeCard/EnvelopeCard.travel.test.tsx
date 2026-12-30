import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { EnvelopeDTO } from "../../lib/api";
import { EnvelopeCard } from "./EnvelopeCard";

// Spec ui-web/envelope-card: "Web travel card".
afterEach(cleanup);

const money = (amount: string, currency: "BRL" | "EUR" = "EUR") => ({ amount, currency });

const exceeded: EnvelopeDTO = {
  id: "trip", ownerId: "owner", name: "Europa", purpose: "TRAVEL", currency: "EUR", role: "OWNER",
  baseAmount: money("0.00"), targetAmount: null, targetReachedAt: null, available: money("-220.00"), isNegative: true,
  wealthAllocation: false, createdAt: "2027-01-05T12:00:00Z", archivedAt: null, version: 0,
  travel: {
    plannedAmount: money("1500.00"), spentAmount: money("1720.00"), remainingAmount: money("0.00"),
    exceededAmount: money("220.00"), startDate: "2027-01-20", endDate: "2027-02-05",
  },
};

function renderCard(envelope: EnvelopeDTO) {
  const handlers = {
    onRegisterExpense: vi.fn(), onManageParticipants: vi.fn(), onManageSharing: vi.fn(), onManageRecurring: vi.fn(),
    onArchive: vi.fn(), onToggleWealthAllocation: vi.fn(),
  };
  render(<ul><EnvelopeCard envelope={envelope} {...handlers} /></ul>);
  return { ...handlers, text: () => screen.getByRole("listitem").textContent!.replace(/\s/g, " ") };
}

function menuItems() {
  const trigger = screen.queryByRole("button", { name: /Mais ações/ });
  if (trigger) fireEvent.click(trigger);
  return screen.queryAllByRole("menuitem").map((item) => item.getAttribute("aria-label") ?? "");
}

describe("EnvelopeCard de viagem", () => {
  it("acima do planejado mostra total, planejado e o quanto passou em texto, e continua registrando", () => {
    const { text, onRegisterExpense } = renderCard(exceeded);

    expect(text()).toContain("Viagem");
    expect(text()).toContain("€ 1.720,00");
    expect(text()).toContain("de € 1.500,00");
    expect(text()).toContain("Passou € 220,00 do planejado");
    expect(text()).not.toContain("R$");
    expect(screen.getByRole("progressbar", { name: "Progresso de Europa" }).getAttribute("value")).toBe("100");
    fireEvent.click(screen.getByRole("button", { name: "Registrar gasto em Europa" }));
    expect(onRegisterExpense).toHaveBeenCalledWith(exceeded);
  });

  it("dentro do planejado mostra o progresso e quanto resta", () => {
    const { text } = renderCard({
      ...exceeded, isNegative: false, available: money("1125.00"),
      travel: { ...exceeded.travel!, spentAmount: money("375.00"), remainingAmount: money("1125.00"), exceededAmount: money("0.00") },
    });

    expect(text()).toMatch(/rest\S* € 1\.125,00|€ 1\.125,00 rest/i);
    expect(text()).not.toMatch(/passou/i);
    expect(screen.getByRole("progressbar", { name: "Progresso de Europa" }).getAttribute("value")).toBe("25");
  });

  it("sem planejado mostra só o total gasto, sem barra nem texto de restante", () => {
    const { text } = renderCard({
      ...exceeded, name: "Bahia", currency: "BRL", isNegative: false,
      baseAmount: money("0.00", "BRL"), available: money("0.00", "BRL"),
      travel: {
        plannedAmount: null, spentAmount: money("2300.00", "BRL"), remainingAmount: null, exceededAmount: null,
        startDate: null, endDate: null,
      },
    });

    expect(text()).toContain("R$ 2.300,00");
    expect(text()).not.toMatch(/rest|passou|planejado|R\$ 0,00/i);
    expect(screen.queryByRole("progressbar")).toBeNull();
  });

  it("mostra o período só quando informado", () => {
    const { text } = renderCard(exceeded);
    expect(text()).toContain("20/01/2027");
    expect(text()).toContain("05/02/2027");
    cleanup();

    const without = renderCard({ ...exceeded, travel: { ...exceeded.travel!, startDate: null, endDate: null } });
    expect(without.text()).not.toMatch(/\d{2}\/\d{2}\/\d{4}/);
  });

  it("dono não vê recorrências nem patrimônio, que a viagem não aceita", () => {
    renderCard(exceeded);

    const items = menuItems();
    expect(items).toContain("Participantes de Europa");
    expect(items).toContain("Encerrar Europa");
    expect(items.join()).not.toMatch(/Recorrências|patrimônio/);
  });

  it("participante não tem ações de editar, encerrar nem gerenciar participantes", () => {
    const { text } = renderCard({ ...exceeded, role: "PARTICIPANT", participantProfile: "MEMBER" });

    expect(text()).toContain("€ 1.720,00");
    expect(menuItems().join()).not.toMatch(/Editar|Encerrar|Arquivar|Participantes/);
    expect(screen.getByRole("button", { name: "Registrar gasto em Europa" })).toBeDefined();
  });

  it("dependente não vê planejado nem totais", () => {
    const { text } = renderCard({
      ...exceeded, role: "PARTICIPANT", participantProfile: "DEPENDENT", isNegative: false, available: money("0.00"),
      travel: {
        plannedAmount: null, spentAmount: null, remainingAmount: null, exceededAmount: null, startDate: null, endDate: null,
      },
    });

    expect(text()).not.toContain("€");
    expect(screen.queryByRole("progressbar")).toBeNull();
    expect(screen.getByRole("button", { name: "Registrar gasto em Europa" })).toBeDefined();
  });
});
