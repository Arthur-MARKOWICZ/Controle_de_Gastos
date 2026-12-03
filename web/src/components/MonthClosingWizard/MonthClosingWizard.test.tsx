import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import type { ApiClient, EnvelopeDTO, MonthClosingDTO } from "../../lib/api";
import { MonthClosingWizard } from "./MonthClosingWizard";
import { MonthClosingGate } from "./MonthClosingGate";

beforeAll(() => {
  HTMLDialogElement.prototype.showModal = vi.fn(function (this: HTMLDialogElement) {
    this.open = true;
  });
  HTMLDialogElement.prototype.close = vi.fn(function (this: HTMLDialogElement) {
    this.open = false;
  });
});

afterEach(cleanup);

function envelope(partial: Partial<EnvelopeDTO> & Pick<EnvelopeDTO, "id" | "name" | "purpose">): EnvelopeDTO {
  return {
    ownerId: "owner",
    baseAmount: { amount: "500.00", currency: "BRL" },
    targetAmount: null,
    targetReachedAt: null,
    available: { amount: "500.00", currency: "BRL" },
    isNegative: false,
    role: "OWNER",
    wealthAllocation: false,
    createdAt: "2026-01-01T00:00:00Z",
    archivedAt: null,
    version: 1,
    ...partial,
  };
}

const goals = [
  envelope({ id: "goal-1", name: "Investimentos", purpose: "GOAL", baseAmount: { amount: "1500.00", currency: "BRL" } }),
  envelope({ id: "lim-1", name: "Lazer", purpose: "LIMIT", baseAmount: { amount: "400.00", currency: "BRL" } }),
];

function closingPayload(overrides: Partial<MonthClosingDTO> = {}): MonthClosingDTO {
  return {
    month: "2026-10",
    pending: true,
    summary: {
      income: "5000.00",
      expenses: "1200.00",
      applied: "800.00",
      netBalance: "3000.00",
    },
    signals: [
      { kind: "UNALLOCATED_INCOME", amount: "100.00" },
      { kind: "LIMIT_UNUSED", envelopeId: "lim-1", name: "Lazer", amount: "80.00" },
      { kind: "GOAL_UNDERFUNDED", envelopeId: "goal-1", name: "Investimentos", amount: "150.00" },
    ],
    overruns: [
      { envelopeId: "lim-2", name: "Combustível", purpose: "LIMIT", amount: "-40.00" },
    ],
    ...overrides,
  };
}

function clientMock(extra: Partial<ApiClient> = {}) {
  return {
    acknowledgeMonthClosing: vi.fn().mockResolvedValue(undefined),
    postMonthClosingActions: vi.fn().mockResolvedValue(undefined),
    getMonthClosing: vi.fn(),
    ...extra,
  } as unknown as ApiClient & Record<string, ReturnType<typeof vi.fn>>;
}

describe("MonthClosingWizard", () => {
  it("abre o wizard com resumo consumi/apliquei, estouros e decisão", async () => {
    const client = clientMock();
    render(
      <MonthClosingWizard
        client={client}
        closing={closingPayload()}
        envelopes={goals}
        onDismissed={vi.fn()}
      />,
    );

    const dialog = screen.getByRole("dialog");
    expect(within(dialog).getByText(/Fechamento de/)).toBeDefined();
    expect(within(dialog).getByText("Consumi")).toBeDefined();
    expect(within(dialog).getByText("Apliquei")).toBeDefined();
    expect(within(dialog).getByText(/R\$\s?1\.200,00/)).toBeDefined();
    expect(within(dialog).getByText(/R\$\s?800,00/)).toBeDefined();

    fireEvent.click(within(dialog).getByRole("button", { name: "Continuar" }));
    expect(within(dialog).getByText("Estouros do mês")).toBeDefined();
    expect(within(dialog).getByText("Combustível")).toBeDefined();

    fireEvent.click(within(dialog).getByRole("button", { name: "Continuar" }));
    expect(within(dialog).getByText("O que fazer com a sobra")).toBeDefined();
    expect(within(dialog).getByRole("button", { name: "Aporte pontual" })).toBeDefined();
    expect(within(dialog).getByRole("button", { name: "Tornar permanente no plano" })).toBeDefined();
  });

  it("Manter o plano faz ack sem CONTRIBUTION e fecha", async () => {
    const client = clientMock();
    const onDismissed = vi.fn();
    render(
      <MonthClosingWizard
        client={client}
        closing={closingPayload()}
        envelopes={goals}
        onDismissed={onDismissed}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Manter o plano" }));

    await waitFor(() => expect(client.acknowledgeMonthClosing).toHaveBeenCalledWith("2026-10"));
    expect(client.postMonthClosingActions).not.toHaveBeenCalled();
    expect(onDismissed).toHaveBeenCalled();
  });

  it("renderiza os três kinds com tons e rótulos em português", () => {
    render(
      <MonthClosingWizard
        client={clientMock()}
        closing={closingPayload({ overruns: [] })}
        envelopes={goals}
        onDismissed={vi.fn()}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Continuar" }));

    const unallocated = screen.getByText("Renda não alocada").closest("li")!;
    expect(unallocated.getAttribute("data-tone")).toBe("accent");
    expect(unallocated.getAttribute("data-kind")).toBe("UNALLOCATED_INCOME");

    const limit = screen.getByText("Economia no limite").closest("li")!;
    expect(limit.getAttribute("data-tone")).toBe("success");
    expect(limit.getAttribute("data-kind")).toBe("LIMIT_UNUSED");

    const goal = screen.getByText("Meta abaixo do plano").closest("li")!;
    expect(goal.getAttribute("data-tone")).toBe("danger");
    expect(goal.getAttribute("data-kind")).toBe("GOAL_UNDERFUNDED");
  });

  it("CTA primário é aporte pontual e secundário tornar permanente", () => {
    render(
      <MonthClosingWizard
        client={clientMock()}
        closing={closingPayload({ overruns: [] })}
        envelopes={goals}
        onDismissed={vi.fn()}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Continuar" }));

    const aporte = screen.getByRole("button", { name: "Aporte pontual" });
    const permanente = screen.getByRole("button", { name: "Tornar permanente no plano" });
    expect(aporte.className).toMatch(/primary/);
    expect(permanente.className).toMatch(/secondary/);
  });

  it("transformar economia em aporte posta CONTRIBUTION sem copy de carry", async () => {
    const client = clientMock();
    const onDismissed = vi.fn();
    render(
      <MonthClosingWizard
        client={client}
        closing={closingPayload({
          overruns: [],
          signals: [
            { kind: "LIMIT_UNUSED", envelopeId: "lim-1", name: "Lazer", amount: "100.00" },
          ],
        })}
        envelopes={goals}
        onDismissed={onDismissed}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Continuar" }));
    fireEvent.click(screen.getByRole("button", { name: "Transformar em aporte" }));

    const dialog = screen.getByRole("dialog");
    // Copy deve negar carry; não afirmar que o limite guarda/carrega saldo.
    expect(within(dialog).getByText(/não guarda saldo para o mês seguinte/i)).toBeDefined();
    expect(within(dialog).queryByText(/o limite guarda saldo/i)).toBeNull();
    expect(within(dialog).queryByText(/saldo é carregado|carry|transferido para o próximo mês/i)).toBeNull();

    fireEvent.change(within(dialog).getByLabelText("Verba de destino"), { target: { value: "goal-1" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Confirmar aporte" }));

    await waitFor(() =>
      expect(client.postMonthClosingActions).toHaveBeenCalledWith("2026-10", {
        contributions: [{ envelopeId: "goal-1", amount: "100.00" }],
      }),
    );
    expect(client.acknowledgeMonthClosing).not.toHaveBeenCalled();
    expect(onDismissed).toHaveBeenCalled();
  });

  it("pula o passo de estouros quando a lista está vazia", () => {
    render(
      <MonthClosingWizard
        client={clientMock()}
        closing={closingPayload({ overruns: [] })}
        envelopes={goals}
        onDismissed={vi.fn()}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Continuar" }));
    expect(screen.getByText("O que fazer com a sobra")).toBeDefined();
    expect(screen.queryByText("Estouros do mês")).toBeNull();
  });
});

describe("MonthClosingGate", () => {
  it("abre o wizard quando pending=true", async () => {
    const client = clientMock({
      getMonthClosing: vi.fn().mockResolvedValue(closingPayload()),
    });

    render(<MonthClosingGate client={client} envelopes={goals} />);

    expect(await screen.findByTestId("month-closing-wizard")).toBeDefined();
    expect(screen.getByText("Consumi")).toBeDefined();
  });

  it("não mostra o ritual do titular para participante (pending=false)", async () => {
    const client = clientMock({
      getMonthClosing: vi.fn().mockResolvedValue(
        closingPayload({
          pending: false,
          summary: { income: "0.00", expenses: "0.00", applied: "0.00", netBalance: "0.00" },
          signals: [],
          overruns: [],
        }),
      ),
    });

    const { container } = render(<MonthClosingGate client={client} envelopes={[]} />);

    await waitFor(() => expect(client.getMonthClosing).toHaveBeenCalled());
    expect(screen.queryByTestId("month-closing-wizard")).toBeNull();
    expect(container.querySelector("[data-testid='month-closing-wizard']")).toBeNull();
  });

  it("não reabre após ack na mesma sessão", async () => {
    const payload = closingPayload();
    const getMonthClosing = vi.fn().mockResolvedValue(payload);
    const client = clientMock({ getMonthClosing });

    render(<MonthClosingGate client={client} envelopes={goals} />);

    await screen.findByTestId("month-closing-wizard");
    fireEvent.click(screen.getByRole("button", { name: "Manter o plano" }));

    await waitFor(() => expect(client.acknowledgeMonthClosing).toHaveBeenCalled());
    expect(screen.queryByTestId("month-closing-wizard")).toBeNull();

    // Mesmo se a API ainda devolver pending (corrida), a sessão não reabre.
    getMonthClosing.mockResolvedValue(payload);
    await waitFor(() => expect(screen.queryByTestId("month-closing-wizard")).toBeNull());
  });
});
