import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ToastProvider } from "../ui/ToastProvider";
import { BudgetSplitPage } from "./BudgetSplitPage";

const request = vi.hoisted(() => vi.fn());
const push = vi.hoisted(() => vi.fn());

vi.mock("next/navigation", () => ({
  useSearchParams: () => ({ get: () => null }),
  useRouter: () => ({ push }),
  usePathname: () => "/verbas/dividir",
}));

vi.mock("../../auth/auth-context", () => {
  const client = { request };
  return { useAuth: () => ({ client, state: "authenticated" }) };
});

const money = (amount: string) => ({ amount, currency: "BRL" });

type View = {
  income: ReturnType<typeof money> | null;
  available: ReturnType<typeof money> | null;
  split: null | {
    template: string;
    parts: Array<{ name: string; purpose: string; wealthAllocation: boolean; percentage: number }>;
  };
};

let view: View;
let postReply: { status: number; body: unknown };

const reply = (status: number, body: unknown) =>
  Promise.resolve({ ok: status < 300, status, json: () => Promise.resolve(body) });

beforeEach(() => {
  view = { income: money("5000.00"), available: money("5000.00"), split: null };
  postReply = { status: 201, body: [] };
  request.mockImplementation((path: string, init?: { method?: string }) => {
    if (path === "/api/v1/envelopes/budget-split") {
      return init?.method === "POST" ? reply(postReply.status, postReply.body) : reply(200, view);
    }
    if (path === "/api/v1/income" && init?.method === "PUT") {
      view = { income: money("5000.00"), available: money("5000.00"), split: null };
      return reply(200, view.income);
    }
    return reply(200, []);
  });
});

afterEach(() => {
  cleanup();
  request.mockReset();
  push.mockReset();
});

const posts = () => request.mock.calls.filter(([, init]) => init?.method === "POST");

function show() {
  render(<ToastProvider><BudgetSplitPage email="ana@example.com" onLogout={vi.fn()} /></ToastProvider>);
}

const button = (name: string | RegExp) => screen.getByRole("button", { name }) as HTMLButtonElement;
const input = (label: string) => screen.getByLabelText(label) as HTMLInputElement;
const change = (element: HTMLElement, value: string) => fireEvent.change(element, { target: { value } });
const part = (n: number) => screen.getByRole("group", { name: `Parte ${n}` });
const reviewPart = (name: string) => within(screen.getByRole("group", { name: `Verbas de ${name}` }));
const text = () => document.body.textContent!.replace(/\s+/g, " ");

async function choose(model: RegExp) {
  show();
  fireEvent.click(await screen.findByRole("button", { name: model }));
}

async function review(model: RegExp = /60\/20\/10\/10/) {
  await choose(model);
  fireEvent.click(button("Revisar verbas"));
}

describe("BudgetSplitPage: modelos e percentuais", () => {
  it("oferece os três modelos com o aviso educativo", async () => {
    show();

    expect(await screen.findByRole("button", { name: /60\/20\/10\/10/ })).toBeDefined();
    expect(button(/50\/30\/20/)).toBeDefined();
    expect(button(/Montar do zero/)).toBeDefined();
    expect(text()).toContain("pontos de partida educativos, não recomendação financeira");
  });

  it("mostra o exemplo 60/20/10/10 sobre R$ 5.000,00", async () => {
    await choose(/60\/20\/10\/10/);

    expect(text()).toContain("Disponível para dividir: R$ 5.000,00");
    ["3.000,00", "1.000,00", "500,00", "500,00"].forEach((value, index) => {
      expect(part(index + 1).textContent!.replace(/\s/g, " ")).toContain(`R$ ${value}`);
    });
    expect(input("Nome da parte 1").value).toBe("Gastos fixos");
    expect(input("Tipo da parte 1").value).toBe("FIXED");
    expect(input("Percentual da parte 1").value).toBe("60");
    expect(input("Alocação de patrimônio da parte 2").checked).toBe(true);
    expect(text()).toContain("Total alocado: R$ 5.000,00");
    expect(text()).toContain("não recomendação financeira");
  });

  it("arredonda para baixo e deixa a sobra como não alocada", async () => {
    view.available = money("1000.01");
    await choose(/50\/30\/20/);

    change(input("Percentual da parte 1"), "33");
    change(input("Percentual da parte 2"), "33");
    change(input("Percentual da parte 3"), "34");

    expect(part(1).textContent!.replace(/\s/g, " ")).toContain("R$ 330,00");
    expect(part(2).textContent!.replace(/\s/g, " ")).toContain("R$ 330,00");
    expect(part(3).textContent!.replace(/\s/g, " ")).toContain("R$ 340,00");
    expect(text()).toContain("Não alocado: R$ 0,01");
  });

  it("bloqueia o avanço acima de 100% e mostra quanto passou", async () => {
    await choose(/60\/20\/10\/10/);

    change(input("Percentual da parte 1"), "70");

    expect(text()).toContain("10% a mais");
    expect(button("Revisar verbas").disabled).toBe(true);
  });

  it("permite avançar abaixo de 100% e mostra o que não foi alocado", async () => {
    await choose(/60\/20\/10\/10/);

    change(input("Percentual da parte 1"), "50");

    expect(text()).toContain("10% não alocados");
    expect(button("Revisar verbas").disabled).toBe(false);
  });

  it("permite incluir e remover partes a partir do zero", async () => {
    await choose(/Montar do zero/);
    expect(input("Nome da parte 1").value).toBe("");

    fireEvent.click(button("Incluir parte"));
    change(input("Nome da parte 2"), "Estudos");
    fireEvent.click(button("Remover parte 1"));

    expect(input("Nome da parte 1").value).toBe("Estudos");
    expect(screen.queryByLabelText("Nome da parte 2")).toBeNull();
  });

  it("abre com a divisão salva", async () => {
    view.split = {
      template: "FIFTY_THIRTY_TWENTY",
      parts: [
        { name: "Necessidades", purpose: "FIXED", wealthAllocation: false, percentage: 55 },
        { name: "Desejos", purpose: "LIMIT", wealthAllocation: false, percentage: 25 },
        { name: "Poupança e investimentos", purpose: "GOAL", wealthAllocation: true, percentage: 20 },
      ],
    };
    show();

    await screen.findByLabelText("Percentual da parte 1");

    expect([1, 2, 3].map((n) => input(`Percentual da parte ${n}`).value)).toEqual(["55", "25", "20"]);
  });
});

describe("BudgetSplitPage: revisão e confirmação", () => {
  it("mostra nome, tipo e valor editáveis antes de criar", async () => {
    await review();

    const fixed = reviewPart("Gastos fixos");
    expect((fixed.getByLabelText("Nome da verba") as HTMLInputElement).value).toBe("Gastos fixos");
    expect((fixed.getByLabelText("Tipo da verba") as HTMLSelectElement).value).toBe("FIXED");
    expect((fixed.getByLabelText("Valor da verba (BRL)") as HTMLInputElement).value).toBe("3.000,00");
    expect(posts()).toHaveLength(0);
  });

  it("quebra uma parte em várias verbas e envia o lote confirmado", async () => {
    await review();
    const fixed = reviewPart("Gastos fixos");
    const names = () => fixed.getAllByLabelText("Nome da verba");
    const values = () => fixed.getAllByLabelText("Valor da verba (BRL)");

    change(names()[0], "Aluguel");
    change(values()[0], "200000");
    fireEvent.click(fixed.getByRole("button", { name: "Adicionar verba" }));
    change(names()[1], "Luz");
    change(values()[1], "30000");
    fireEvent.click(fixed.getByRole("button", { name: "Adicionar verba" }));
    change(names()[2], "Internet");
    change(values()[2], "10000");

    expect(screen.getByRole("group", { name: "Verbas de Gastos fixos" }).textContent!.replace(/\s/g, " "))
      .toContain("R$ 600,00 livres nesta parte");
    fireEvent.click(button("Criar verbas"));

    await waitFor(() => expect(push).toHaveBeenCalledWith("/verbas"));
    expect(posts()).toHaveLength(1);
    const body = JSON.parse(posts()[0][1].body);
    expect(body.template).toBe("SIXTY_TWENTY");
    expect(body.expectedAvailable).toEqual(money("5000.00"));
    expect(body.parts).toHaveLength(4);
    expect(body.parts[0]).toEqual({ name: "Gastos fixos", purpose: "FIXED", wealthAllocation: false, percentage: 60 });
    expect(body.envelopes.map((e: { name: string }) => e.name))
      .toEqual(["Aluguel", "Luz", "Internet", "Investimento", "Reserva de emergência", "Lazer"]);
    expect(body.envelopes[0]).toEqual(
      { name: "Aluguel", purpose: "FIXED", wealthAllocation: false, amount: money("2000.00") });
    expect(body.envelopes[3]).toEqual(
      { name: "Investimento", purpose: "GOAL", wealthAllocation: true, amount: money("1000.00") });
  });

  it("bloqueia a confirmação quando as verbas passam do disponível", async () => {
    await review();

    change(reviewPart("Gastos fixos").getByLabelText("Valor da verba (BRL)"), "300001");

    expect(text()).toContain("R$ 0,01 acima do disponível");
    expect(button("Criar verbas").disabled).toBe(true);
  });

  it("não cria nada ao voltar da revisão", async () => {
    await review();

    fireEvent.click(button("Voltar"));

    expect(input("Percentual da parte 1").value).toBe("60");
    expect(posts()).toHaveLength(0);
  });

  it.each(["percentuais", "revisão"])("fecha no passo de %s sem criar nada", async (step) => {
    await choose(/60\/20\/10\/10/);
    if (step === "revisão") fireEvent.click(button("Revisar verbas"));

    fireEvent.click(button("Cancelar"));

    expect(push).toHaveBeenCalledWith("/verbas");
    expect(posts()).toHaveLength(0);
  });

  it("em BUDGET_SPLIT_STALE atualiza o disponível, mantém os percentuais e pede nova revisão", async () => {
    await choose(/60\/20\/10\/10/);
    change(input("Percentual da parte 1"), "50");
    fireEvent.click(button("Revisar verbas"));
    postReply = { status: 409, body: { code: "BUDGET_SPLIT_STALE", detail: "O disponível mudou", title: "Conflito" } };
    view = { ...view, available: money("4800.00") };

    fireEvent.click(button("Criar verbas"));

    await waitFor(() => expect(text()).toContain("Disponível para dividir: R$ 4.800,00"));
    expect(text()).toMatch(/disponível mudou/i);
    expect(input("Percentual da parte 1").value).toBe("50");
    expect(screen.queryByRole("button", { name: "Criar verbas" })).toBeNull();
    expect(push).not.toHaveBeenCalled();
  });
});

describe("BudgetSplitPage: sem renda livre", () => {
  it("sem renda cadastrada leva primeiro ao cadastro da renda", async () => {
    view = { income: null, available: null, split: null };
    show();

    const amount = await screen.findByLabelText("Valor da renda (BRL)");
    expect(screen.queryByRole("button", { name: /60\/20\/10\/10/ })).toBeNull();
    change(amount, "500000");
    fireEvent.click(button("Salvar renda"));

    expect(await screen.findByRole("button", { name: /60\/20\/10\/10/ })).toBeDefined();
    expect(posts()).toHaveLength(0);
  });

  it("com disponível zero explica que não há renda livre e não deixa confirmar", async () => {
    view.available = money("0.00");
    show();

    await waitFor(() => expect(text()).toMatch(/não há renda livre/i));
    expect(screen.queryByRole("button", { name: "Revisar verbas" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Criar verbas" })).toBeNull();
  });
});
