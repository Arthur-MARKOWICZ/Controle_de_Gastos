import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import type { EnvelopeDTO } from "../../lib/api";
import { EnvelopeCard } from "./EnvelopeCard";

const brl = (amount: string) => ({ amount, currency: "BRL" as const });

function goal(deadline: EnvelopeDTO["deadline"], role: EnvelopeDTO["role"] = "OWNER"): EnvelopeDTO {
  return {
    id: "g", ownerId: "o", name: "Viagem", purpose: "SAVINGS_TARGET", baseAmount: brl("0.00"), targetAmount: brl("1000.00"),
    targetReachedAt: null, available: brl("0.00"), isNegative: false, role, wealthAllocation: false,
    createdAt: "2026-09-01T00:00:00Z", archivedAt: null, version: 0, deadline,
  };
}

const open = { targetMonth: "2027-02", status: "OPEN" as const, monthsLeft: 3, monthlyRequired: brl("333.34") };

afterEach(cleanup);

describe("EnvelopeCard com prazo", () => {
  it("informa o aporte mensal necessário até o mês do prazo", () => {
    render(<ul><EnvelopeCard variant="verbas" envelope={goal(open)} /></ul>);

    expect(document.body.textContent).toMatch(/R\$\s*333,34 por mês até fevereiro de 2027/);
  });

  it("avisa prazo vencido sem pedir aporte", () => {
    render(<ul><EnvelopeCard variant="verbas" envelope={goal({ targetMonth: "2027-02", status: "OVERDUE", monthsLeft: 0, monthlyRequired: null })} /></ul>);

    expect(screen.getByText(/prazo vencido/i)).toBeDefined();
    expect(document.body.textContent).not.toMatch(/por mês até/);
  });

  it("meta atingida não pede aporte", () => {
    const envelope = { ...goal({ ...open, status: "REACHED", monthlyRequired: brl("0.00") }), available: brl("1000.00") };
    render(<ul><EnvelopeCard variant="verbas" envelope={envelope} /></ul>);

    expect(screen.getByText(/meta alcançada/i)).toBeDefined();
    expect(document.body.textContent).not.toMatch(/por mês até/);
  });

  it("participante vê o prazo sem controle para alterá-lo", () => {
    render(<ul><EnvelopeCard variant="verbas" envelope={goal(open, "PARTICIPANT")} onEditTarget={() => undefined} onRegisterExpense={() => undefined} /></ul>);

    expect(document.body.textContent).toMatch(/fevereiro de 2027/);
    expect(screen.queryByRole("button", { name: /alvo|prazo/i })).toBeNull();
    expect(screen.queryByRole("menuitem", { name: /alvo|prazo/i })).toBeNull();
  });
});
