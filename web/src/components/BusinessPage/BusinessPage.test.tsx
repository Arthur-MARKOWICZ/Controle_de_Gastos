import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import axe from "axe-core";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { BusinessPage, type BusinessApi } from "./BusinessPage";

beforeEach(() => {
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(new Date("2027-03-20T15:00:00Z"));
});

afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

const brl = (amount: string) => ({ amount, currency: "BRL" });

function setup(type: "MEI" | "AUTONOMOUS" | null) {
  const mei = type === "MEI";
  const api: BusinessApi = {
    getBusinessProfile: vi.fn().mockResolvedValue(
      type && { type, openingDate: mei ? "2025-01-10" : null, budgetMode: "SEPARATE" },
    ),
    saveBusinessProfile: vi.fn().mockImplementation(async (body) => ({ budgetMode: "SEPARATE", ...body })),
    deleteBusinessProfile: vi.fn().mockResolvedValue(undefined),
    listBusinessRevenues: vi.fn().mockResolvedValue({
      items: [{ id: "r1", amount: brl("93500.00"), description: "Consultoria", receivedOn: "2027-02-10" }],
    }),
    createBusinessRevenue: vi.fn().mockResolvedValue(undefined),
    deleteBusinessRevenue: vi.fn().mockResolvedValue(undefined),
    getBusinessSummary: vi.fn().mockResolvedValue({
      year: 2027,
      revenue: brl("93500.00"),
      limit: mei ? brl("110000.00") : null,
      percent: mei ? 85 : null,
      remaining: mei ? brl("16500.00") : null,
      law: mei ? "LC 238/2026" : null,
      checkedOn: mei ? "2026-12-23" : null,
    }),
    listDas: vi.fn().mockResolvedValue({
      items: [{ competence: "2027-01", dueDate: "2027-02-20", paid: false }],
    }),
    setDasPaid: vi.fn().mockResolvedValue(undefined),
  };
  const view = render(<BusinessPage api={api} />);
  return { api, ...view };
}

const text = () => document.body.textContent ?? "";

describe("BusinessPage", () => {
  it("MEI perto do limite vê percentual, restante, aviso, fonte com data e o aviso do contador", async () => {
    setup("MEI");

    await waitFor(() => expect(text()).toMatch(/85\s?%/));
    expect(text()).toMatch(/16\.500,00/);
    expect(text()).toMatch(/perto do limite|aproxim/i);
    expect(text()).toMatch(/LC 238\/2026/);
    expect(text()).toMatch(/23\/12\/2026/);
    expect(text()).toMatch(/não substitui um contador/i);
  });

  it("autônomo vê receitas, sem limite nem DAS", async () => {
    const { api } = setup("AUTONOMOUS");

    expect(await screen.findByText("Consultoria")).toBeDefined();
    expect(text()).not.toMatch(/limite/i);
    expect(text()).not.toMatch(/\bDAS\b/);
    expect(text()).toMatch(/não substitui um contador/i);
    expect(api.listDas).not.toHaveBeenCalled();
  });

  it("registra uma receita com valor em string decimal", async () => {
    const { api } = setup("MEI");

    fireEvent.change(await screen.findByLabelText("Descrição"), { target: { value: "Serviço" } });
    fireEvent.change(screen.getByLabelText("Valor (BRL)"), { target: { value: "150000" } });
    fireEvent.change(screen.getByLabelText("Data de recebimento"), { target: { value: "2027-03-10" } });
    fireEvent.click(screen.getByRole("button", { name: "Registrar receita" }));

    await waitFor(() => expect(api.createBusinessRevenue).toHaveBeenCalledWith({
      amount: brl("1500.00"), description: "Serviço", receivedOn: "2027-03-10",
    }));
  });

  it("marca o DAS de uma competência como pago", async () => {
    const { api } = setup("MEI");

    fireEvent.click(await screen.findByRole("checkbox", { name: /01\/2027|janeiro de 2027/i }));

    await waitFor(() => expect(api.setDasPaid).toHaveBeenCalledWith("2027-01", true));
  });

  it("sem perfil, permite ativar um MEI com data de abertura", async () => {
    const { api } = setup(null);

    fireEvent.change(await screen.findByLabelText("Tipo de negócio"), { target: { value: "MEI" } });
    fireEvent.change(screen.getByLabelText("Data de abertura"), { target: { value: "2027-03-15" } });
    fireEvent.click(screen.getByRole("button", { name: "Ativar perfil" }));

    await waitFor(() => expect(api.saveBusinessProfile).toHaveBeenCalledWith(
      expect.objectContaining({ type: "MEI", openingDate: "2027-03-15" }),
    ));
    expect(text()).toMatch(/não substitui um contador/i);
  });

  it("não tem violações de acessibilidade", async () => {
    const { container } = setup("MEI");
    await waitFor(() => expect(text()).toMatch(/85\s?%/));

    const result = await axe.run(container, { rules: { "color-contrast": { enabled: false } } });

    expect(result.violations).toEqual([]);
  });
});
