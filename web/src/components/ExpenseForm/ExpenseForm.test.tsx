import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ExpenseForm, overdraftNotice } from "./ExpenseForm";
import type { EnvelopeDTO } from "../../lib/api";

const request = vi.hoisted(() => vi.fn());

vi.mock("../../auth/auth-context", () => ({
  useAuth: () => ({ client: { request } }),
}));

const envelope: EnvelopeDTO = {
  id: "env-1", ownerId: "owner", name: "Combustível", purpose: "LIMIT",
  baseAmount: { amount: "400.00", currency: "BRL" }, available: { amount: "240.00", currency: "BRL" },
  isNegative: false, role: "OWNER", wealthAllocation: false, createdAt: "2026-10-01T00:00:00Z", archivedAt: null, version: 0,
} as EnvelopeDTO;

const eur = (amount: string) => ({ amount, currency: "EUR" as const });
const europe: EnvelopeDTO = {
  ...envelope, name: "Europa", purpose: "TRAVEL", currency: "EUR", baseAmount: eur("0.00"), available: eur("50.00"),
  travel: {
    plannedAmount: eur("1500.00"), spentAmount: eur("1450.00"), remainingAmount: eur("50.00"), exceededAmount: eur("0.00"),
    startDate: null, endDate: null,
  },
};

function typeAmount(digits: string) {
  fireEvent.change(screen.getByLabelText("Valor (BRL)"), { target: { value: digits } });
}

afterEach(() => {
  cleanup();
  request.mockReset();
});

describe("ExpenseForm", () => {
  it("mostra o saldo que restará após o gasto", () => {
    render(<ExpenseForm envelope={envelope} onSuccess={vi.fn()} onCancel={vi.fn()} />);

    typeAmount("5000");

    expect(screen.getByText(/Saldo após o gasto:\s*R\$\s*190,00/)).toBeDefined();
    expect(screen.queryByText(/saldo negativo/i)).toBeNull();
  });

  it("avisa, sem bloquear, quando o gasto deixa a verba negativa", async () => {
    request.mockResolvedValue({ ok: true, status: 201, json: () => Promise.resolve({ id: "e1" }) });
    const onSuccess = vi.fn();
    render(<ExpenseForm envelope={envelope} onSuccess={onSuccess} onCancel={vi.fn()} />);

    typeAmount("30050");

    expect(screen.getByText(/Saldo após o gasto:\s*-R\$\s*60,50/)).toBeDefined();
    expect(screen.getByText(/verba ficará com saldo negativo/i)).toBeDefined();
    expect((screen.getByRole("button", { name: "Registrar gasto" }) as HTMLButtonElement).disabled).toBe(false);

    fireEvent.submit(screen.getByLabelText("Valor (BRL)").closest("form")!);

    await waitFor(() =>
      expect(onSuccess).toHaveBeenCalledWith({ entryId: "e1", targetJustReached: false, balanceAfter: "-60.50" }),
    );
  });

  it("não mostra prévia de saldo para aporte", async () => {
    request.mockResolvedValue({ ok: true, status: 201, json: () => Promise.resolve({ id: "e1", targetJustReached: true }) });
    const onSuccess = vi.fn();
    render(<ExpenseForm envelope={{ ...envelope, purpose: "GOAL" }} kind="CONTRIBUTION" onSuccess={onSuccess} onCancel={vi.fn()} />);

    typeAmount("5000");
    expect(screen.queryByText(/Saldo após o gasto/)).toBeNull();

    fireEvent.submit(screen.getByLabelText("Valor (BRL)").closest("form")!);

    await waitFor(() =>
      expect(onSuccess).toHaveBeenCalledWith({ entryId: "e1", targetJustReached: true, balanceAfter: null }),
    );
  });

  it("liga o erro de valor ao próprio campo e move o foco para ele", async () => {
    const onSuccess = vi.fn();
    render(<ExpenseForm envelope={envelope} onSuccess={onSuccess} onCancel={vi.fn()} />);

    // submit direto: o `required` nativo nem deixa o clique chegar ao handler com o campo vazio
    fireEvent.submit(screen.getByLabelText("Valor (BRL)").closest("form")!);

    const amount = screen.getByLabelText("Valor (BRL)");
    expect(amount.getAttribute("aria-invalid")).toBe("true");

    const describedBy = amount.getAttribute("aria-describedby") ?? "";
    const messageId = describedBy.split(" ").find((id) => document.getElementById(id)?.getAttribute("role") === "alert");
    expect(messageId).toBeDefined();
    expect(document.getElementById(messageId!)!.textContent).toMatch(/duas casas decimais/);

    expect(document.activeElement).toBe(amount);
    expect(onSuccess).not.toHaveBeenCalled();
  });

  it("mantém o Notice do topo só para erro inesperado, preservando o valor digitado", async () => {
    request.mockRejectedValue(new Error("boom"));
    render(<ExpenseForm envelope={envelope} onSuccess={vi.fn()} onCancel={vi.fn()} />);

    typeAmount("5000");
    fireEvent.click(screen.getByRole("button", { name: "Registrar gasto" }));

    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toMatch(/inesperado/i);
    expect(screen.getByLabelText("Valor (BRL)").getAttribute("aria-invalid")).toBeNull();
    expect((screen.getByLabelText("Valor (BRL)") as HTMLInputElement).value).toBe("50,00");
  });

  it("em viagem em euro, usa o símbolo do euro no campo e na prévia e envia em EUR", async () => {
    request.mockResolvedValue({ ok: true, status: 201, json: () => Promise.resolve({ id: "e1" }) });
    render(<ExpenseForm envelope={europe} onSuccess={vi.fn()} onCancel={vi.fn()} />);
    const amount = screen.getByLabelText(/^Valor/);
    const form = amount.closest("form")!;
    expect(form.textContent).toContain("€");

    fireEvent.change(amount, { target: { value: "4000" } });
    expect(form.textContent).toMatch(/€\s10,00/);
    expect(form.textContent).not.toMatch(/R\$|BRL/);
    fireEvent.submit(form);

    await waitFor(() => expect(request).toHaveBeenCalled());
    expect(JSON.parse(request.mock.calls[0][1].body).amount).toEqual({ amount: "40.00", currency: "EUR" });
  });

  it("o aviso após o gasto em viagem fala em planejado, não em saldo negativo", () => {
    expect(overdraftNotice({ entryId: "e1", targetJustReached: false, balanceAfter: "-20.00" }, "EUR", true))
      .toBe(". A viagem vai passar do planejado");
    expect(overdraftNotice({ entryId: "e1", targetJustReached: false, balanceAfter: "-20.00" }, "EUR", true))
      .not.toMatch(/saldo negativo/i);
  });

  it("viagem sem planejado não mostra saldo depois do gasto nem aviso de saldo negativo", () => {
    render(
      <ExpenseForm
        envelope={{
          ...europe, available: { amount: "0.00", currency: "EUR" },
          travel: { ...europe.travel!, plannedAmount: null, remainingAmount: null, exceededAmount: null },
        }}
        onSuccess={vi.fn()} onCancel={vi.fn()}
      />,
    );

    fireEvent.change(screen.getByLabelText(/^Valor/), { target: { value: "4000" } });

    expect(screen.queryByText(/saldo/i)).toBeNull();
  });
});
