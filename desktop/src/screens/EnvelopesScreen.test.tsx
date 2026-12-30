import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { EnvelopesScreen } from "./EnvelopesScreen";
import { envelope, pacePath, paceRow, summary, summaryPath } from "../lib/fixtures";
import { installFakeIpc, resetIpc } from "../lib/test-ipc";
import type { FakeIpc } from "../lib/test-ipc";
import type { LimitSpendingPaceRowDTO, SummaryEnvelope } from "../lib/types";

afterEach(() => {
  cleanup();
  resetIpc();
});

const semEfeito = () => {};

function montar(envelopes: SummaryEnvelope[], pace: LimitSpendingPaceRowDTO[] = []): FakeIpc {
  const ipc = installFakeIpc()
    .onApi(summaryPath("2026-11"), {
      status: 200,
      body: summary({ envelopes }),
    })
    .onApi(pacePath("2026-11"), { status: 200, body: pace });
  render(
    <EnvelopesScreen
      month="2026-11"
      onMonthChange={vi.fn()}
      revision={0}
      onRegistered={semEfeito}
      onAuthRequired={semEfeito}
    />,
  );
  return ipc;
}

function linha(nome: string): HTMLElement {
  return screen.getByText(nome).closest("li") as HTMLElement;
}

describe("8.1 verbas visíveis no mês", () => {
  it("o dono vê a própria verba com o disponível da API", async () => {
    montar([envelope({ name: "Moradia", available: { amount: "1200.00", currency: "BRL" } })]);

    await screen.findByText("Moradia");
    expect(linha("Moradia").querySelector("[data-amount]")).toHaveAttribute(
      "data-amount",
      "1200.00",
    );
    expect(linha("Moradia").textContent).toContain("Compromisso fixo");
  });

  it("o participante vê a verba compartilhada", async () => {
    montar([
      envelope({
        id: "env-mercado",
        name: "Mercado",
        purpose: "LIMIT",
        role: "PARTICIPANT",
        available: { amount: "80.50", currency: "BRL" },
      }),
    ]);

    await screen.findByText("Mercado");
    expect(linha("Mercado").querySelector("[data-amount]")).toHaveAttribute(
      "data-amount",
      "80.50",
    );
    expect(linha("Mercado").textContent).toContain("compartilhada");
  });

  it("verba de terceiro não aparece", async () => {
    // A API só devolve o que o usuário pode ver; o cliente não completa a lista.
    montar([envelope({ name: "Moradia" })]);

    await screen.findByText("Moradia");
    expect(screen.queryByText("Viagem")).toBeNull();
  });

  it("a lista vem do resumo, não de GET /api/v1/envelopes", async () => {
    const ipc = montar([envelope({ name: "Moradia" })]);

    await screen.findByText("Moradia");
    expect(ipc.pathsCalled()).toContain(summaryPath("2026-11"));
    // Naquele contrato `available` espelharia `baseAmount` e `isNegative` seria
    // sempre falso — por isso ele não pode ser consultado aqui.
    expect(ipc.pathsCalled().some((p) => p.startsWith("/api/v1/envelopes"))).toBe(false);
  });
});

describe("8.2 verba negativa", () => {
  it('"Lazer" com -15.00 indica negativo em texto e segue permitindo gasto', async () => {
    montar([
      envelope({
        id: "env-lazer",
        name: "Lazer",
        purpose: "LIMIT",
        available: { amount: "-15.00", currency: "BRL" },
        isNegative: true,
      }),
    ]);

    await screen.findByText("Lazer");
    const item = linha("Lazer");
    expect(item.textContent).toContain("Saldo negativo");
    expect(item.querySelector("[data-amount]")).toHaveAttribute("data-amount", "-15.00");
    // A ação de registrar gasto continua oferecida.
    expect(
      screen.getByRole("button", { name: /Registrar gasto/ }),
    ).toBeTruthy();
  });
});

describe("8.3 mês vazio", () => {
  it("sem verbas mostra estado vazio e nenhum valor inventado", async () => {
    montar([]);

    expect(await screen.findByText(/Nenhuma verba neste mês/)).toBeTruthy();
    expect(screen.queryByRole("list", { name: "Verbas do mês" })).toBeNull();
    expect(document.querySelector("[data-amount]")).toBeNull();
  });
});

describe("9.5 atalho da janela", () => {
  it("Ctrl+N abre a captura quando há verba gastável", async () => {
    const user = userEvent.setup();
    montar([envelope({ name: "Moradia" })]);
    await screen.findByText("Moradia");

    await user.keyboard("{Control>}n{/Control}");

    expect(await screen.findByRole("dialog", { name: "Registrar gasto" })).toBeTruthy();
    // O foco vai para o formulário.
    await waitFor(() => expect(screen.getByLabelText("Valor")).toHaveFocus());
  });

  it("sem verba gastável o atalho não abre nada", async () => {
    const user = userEvent.setup();
    montar([]);
    await screen.findByText(/Nenhuma verba neste mês/);

    await user.keyboard("{Control>}n{/Control}");

    expect(screen.queryByRole("dialog")).toBeNull();
  });
});

describe("recorrências na lista de verbas", () => {
  it("o dono abre as recorrências da verba", async () => {
    const user = userEvent.setup();
    const ipc = montar([envelope({ name: "Moradia" })]);
    ipc.onApi("/api/v1/envelopes/env-1/recurring-entries", { status: 200, body: [] });
    await screen.findByText("Moradia");

    await user.click(screen.getByRole("button", { name: "Recorrências de Moradia" }));

    expect(await screen.findByText("Nenhuma recorrência ainda.")).toBeTruthy();
  });

  it("o participante não vê recorrências", async () => {
    montar([envelope({ name: "Mercado", purpose: "LIMIT", role: "PARTICIPANT" })]);
    await screen.findByText("Mercado");

    expect(screen.queryByRole("button", { name: "Recorrências de Mercado" })).toBeNull();
  });
});

describe("ritmo de LIMIT", () => {
  it("mostra o dia de estouro só em verba LIMIT", async () => {
    montar(
      [
        envelope({
          id: "env-limit",
          name: "Combustível",
          purpose: "LIMIT",
          available: { amount: "200.00", currency: "BRL" },
        }),
        envelope({ id: "env-fix", name: "Moradia", purpose: "FIXED" }),
      ],
      [
        paceRow({
          envelopeId: "env-limit",
          name: "Combustível",
          projectedOverrunDay: "2026-11-20",
          month: "2026-11",
        }),
      ],
    );

    await screen.findByText(/Estouro projetado em 20\/11\/2026/);
    expect(linha("Moradia").textContent).not.toContain("Estouro projetado");
  });

  it("mês sem LIMIT não inventa ritmo", async () => {
    montar([envelope({ name: "Moradia", purpose: "FIXED" })], []);
    await screen.findByText("Moradia");
    expect(screen.queryByText(/Estouro projetado|por dia até o fim/)).toBeNull();
  });
});

describe("viagens", () => {
  const eur = (amount: string) => ({ amount, currency: "EUR" });
  const texto = (nome: string) => (linha(nome).textContent ?? "").replace(/\s/g, " ");

  const europa = (overrides: Partial<SummaryEnvelope> = {}) =>
    envelope({
      id: "env-europa",
      name: "Europa",
      purpose: "TRAVEL",
      currency: "EUR",
      baseAmount: eur("0.00"),
      available: eur("-220.00"),
      isNegative: true,
      travel: {
        plannedAmount: eur("1500.00"),
        spentAmount: eur("1720.00"),
        remainingAmount: eur("0.00"),
        exceededAmount: eur("220.00"),
        startDate: null,
        endDate: null,
      },
      ...overrides,
    });

  it("mostra a natureza, o total em euro e quanto passou do planejado", async () => {
    montar([europa()]);

    await screen.findByText("Europa");
    expect(texto("Europa")).toContain("Viagem");
    expect(texto("Europa")).toContain("€ 1.720,00");
    expect(texto("Europa")).toMatch(/passou € 220,00/i);
    expect(texto("Europa")).not.toContain("R$");
  });

  it("dentro do planejado mostra quanto resta; sem planejado, só o total", async () => {
    montar([
      europa({
        isNegative: false,
        available: eur("500.00"),
        travel: { ...europa().travel!, spentAmount: eur("1000.00"), remainingAmount: eur("500.00"), exceededAmount: eur("0.00") },
      }),
      europa({
        id: "env-londres",
        name: "Londres",
        isNegative: false,
        available: eur("0.00"),
        travel: { ...europa().travel!, spentAmount: eur("30.00"), plannedAmount: null, remainingAmount: null, exceededAmount: null },
      }),
    ]);

    await screen.findByText("Europa");
    expect(texto("Europa")).toMatch(/rest\S* € 500,00|€ 500,00 rest/i);
    expect(texto("Londres")).toContain("€ 30,00");
    expect(texto("Londres")).not.toMatch(/rest|passou|€ 0,00/i);
  });

  it("não oferece criar, editar nem recorrência em viagem", async () => {
    montar([europa()]);

    await screen.findByText("Europa");
    expect(screen.queryByRole("button", { name: /criar|nova|editar/i })).toBeNull();
    expect(screen.queryByRole("button", { name: "Recorrências de Europa" })).toBeNull();
    expect(screen.getByRole("button", { name: /Registrar gasto/ })).toBeTruthy();
  });

  it("dependente vê a viagem sem nenhum valor", async () => {
    montar([
      europa({
        role: "PARTICIPANT",
        isNegative: false,
        available: eur("0.00"),
        travel: {
          plannedAmount: null, spentAmount: null, remainingAmount: null, exceededAmount: null, startDate: null, endDate: null,
        },
      }),
    ]);

    await screen.findByText("Europa");
    expect(texto("Europa")).not.toContain("€");
  });
});
