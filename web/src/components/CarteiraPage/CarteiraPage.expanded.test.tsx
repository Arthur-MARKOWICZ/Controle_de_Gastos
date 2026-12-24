import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { ThemeProvider } from "../../theme/ThemeProvider";
import { CarteiraPage } from "./CarteiraPage";

beforeAll(() => {
  HTMLDialogElement.prototype.showModal = vi.fn(function (this: HTMLDialogElement) {
    this.open = true;
  });
  HTMLDialogElement.prototype.close = vi.fn(function (this: HTMLDialogElement) {
    this.open = false;
  });
});

const mockRequest = vi.fn();
const mockClient = { request: mockRequest };

vi.mock("../../auth/auth-context", () => ({
  useAuth: () => ({ client: mockClient }),
}));

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
const money = (amount: string) => ({ amount, currency: "BRL" });
const API = "/api/v1/investments";

const summary = {
  complete: true,
  totalCost: money("22000.00"),
  totalCurrent: money("23111.00"),
  totalPnl: money("1111.00"),
  totalNet: money("22911.00"),
  totalIncome: money("50.00"),
  stocks: [],
  fiis: [
    {
      ticker: "MXRF11",
      quantity: 100,
      averagePrice: money("10.00"),
      acquisitionCost: money("1000.00"),
      currentValue: money("1100.00"),
      pnl: money("100.00"),
      quotedAt: "2026-11-26T20:00:00Z",
      lots: [],
    },
  ],
  cdbs: [
    {
      id: "lci-1",
      product: "LCI",
      principal: money("1000.00"),
      indexer: "PREFIXED",
      cdiPercent: null,
      estimatedValue: money("1001.00"),
      pnl: money("1.00"),
      iof: money("0.00"),
      incomeTax: money("0.00"),
      netValue: money("1001.00"),
    },
  ],
  treasuries: [
    {
      id: "t-1",
      type: "SELIC",
      maturityDate: "2031-03-01",
      quantity: "2.00",
      unitPrice: money("10000.00"),
      cost: money("20000.00"),
      purchaseDate: "2025-11-26",
      currentValue: money("21000.00"),
      priceDate: "2026-11-25",
      pnl: money("1000.00"),
      iof: money("0.00"),
      incomeTax: money("175.00"),
      netValue: money("20825.00"),
    },
  ],
  savings: [
    {
      id: "s-1",
      amount: money("1000.00"),
      depositDate: "2026-09-26",
      balance: money("1010.02"),
      iof: money("0.00"),
      incomeTax: money("0.00"),
      netValue: money("1010.02"),
    },
  ],
};

const empty = {
  ...summary,
  totalCost: money("0.00"),
  totalCurrent: money("0.00"),
  totalPnl: money("0.00"),
  totalNet: money("0.00"),
  totalIncome: money("0.00"),
  fiis: [],
  cdbs: [],
  treasuries: [],
  savings: [],
};

const month = {
  month: "2026-11",
  complete: true,
  fixedIncome: { cost: money("1000.00"), current: money("1001.00") },
  treasury: { cost: money("20000.00"), current: money("21000.00") },
  savings: { cost: money("1000.00"), current: money("1010.02") },
  stocks: { cost: money("0.00"), current: money("0.00") },
  fiis: { cost: money("1000.00"), current: money("1100.00") },
  fiagros: { cost: money("0.00"), current: money("0.00") },
};

const bond = { type: "SELIC", maturityDate: "2031-03-01", unitPrice: money("10500.00"), priceDate: "2026-11-25" };

/** Respostas por "MÉTODO url": a tela é livre para escolher a ordem das leituras. */
let routes: Record<string, () => Response>;

beforeEach(() => {
  routes = {
    [`GET ${API}/summary`]: () => json(200, summary),
    [`GET ${API}/incomes`]: () => json(200, []),
    [`GET ${API}/evolution`]: () => json(200, [month]),
    [`GET ${API}/treasury-bonds`]: () => json(200, [bond]),
  };
  mockRequest.mockImplementation(async (url: string, init?: { method?: string }) => {
    const route = routes[`${init?.method ?? "GET"} ${url}`];
    return route ? route() : json(404, { title: "rota não simulada" });
  });
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

function renderHub() {
  render(
    <ThemeProvider>
      <CarteiraPage email="titular@example.com" onLogout={vi.fn()} />
    </ThemeProvider>,
  );
}

const region = (name: string) => screen.findByRole("region", { name });
const type = (dialog: HTMLElement, label: string, value: string) =>
  fireEvent.change(within(dialog).getByLabelText(label), { target: { value } });
const open = async (button: string) => {
  fireEvent.click((await screen.findAllByRole("button", { name: button }))[0]);
  return screen.getByRole("dialog");
};
const sentBody = (url: string) =>
  JSON.parse(mockRequest.mock.calls.find(([u, init]) => u === url && init?.method === "POST")![1].body as string);

describe("CarteiraPage — produtos novos", () => {
  it("lista cada produto na sua seção, com a data do preço do Tesouro", async () => {
    renderHub();

    expect(within(await region("Tesouro Direto")).getByText(/25\/11\/2026/)).toBeDefined();
    expect(within(await region("Tesouro Direto")).getAllByText(/21\.000,00/).length).toBeGreaterThan(0);
    expect(within(await region("Poupança")).getAllByText(/1\.010,02/).length).toBeGreaterThan(0);
    expect(within(await region("FIIs")).getByText("MXRF11")).toBeDefined();
    expect(screen.getAllByText(/LCI/).length).toBeGreaterThan(0);
  });

  it("cadastra uma posição do Tesouro escolhida no catálogo", async () => {
    routes[`GET ${API}/summary`] = () => json(200, empty);
    routes[`POST ${API}/treasury-positions`] = () => {
      routes[`GET ${API}/summary`] = () => json(200, summary);
      return json(201, summary.treasuries[0]);
    };
    renderHub();

    const dialog = await open("Cadastrar Tesouro");
    await within(dialog).findByRole("option", { name: /selic.*2031/i });
    type(dialog, "Título", (within(dialog).getByRole("option", { name: /selic.*2031/i }) as HTMLOptionElement).value);
    type(dialog, "Quantidade", "2,00");
    type(dialog, "Preço unitário pago (BRL)", "1000000");
    type(dialog, "Data de compra", "2025-11-26");
    fireEvent.click(within(dialog).getByRole("button", { name: "Salvar título" }));

    expect(within(await region("Tesouro Direto")).getByText(/25\/11\/2026/)).toBeDefined();
    expect(sentBody(`${API}/treasury-positions`)).toEqual({
      type: "SELIC",
      maturityDate: "2031-03-01",
      quantity: "2.00",
      unitPrice: money("10000.00"),
      purchaseDate: "2025-11-26",
    });
  });

  it("cadastra depósito de poupança e, se a API recusa, mantém o que foi digitado", async () => {
    routes[`POST ${API}/savings-deposits`] = () =>
      json(400, { code: "INVALID_REQUEST", title: "Requisição inválida", detail: "Data anterior a 04/05/2012" });
    renderHub();

    const dialog = await open("Cadastrar poupança");
    type(dialog, "Valor (BRL)", "100000");
    type(dialog, "Data do depósito", "2012-05-03");
    fireEvent.click(within(dialog).getByRole("button", { name: "Salvar depósito" }));

    expect(await within(dialog).findByText("Data anterior a 04/05/2012")).toBeDefined();
    expect((within(dialog).getByLabelText("Valor (BRL)") as HTMLInputElement).value).toMatch(/1\.000,00/);
    expect((within(dialog).getByLabelText("Data do depósito") as HTMLInputElement).value).toBe("2012-05-03");
  });

  it("cadastra LCA pelo formulário de renda fixa com o campo Produto", async () => {
    routes[`POST ${API}/cdbs`] = () => json(201, summary.cdbs[0]);
    renderHub();

    const dialog = await open("Cadastrar CDB");
    type(dialog, "Produto", "LCA");
    type(dialog, "Valor aplicado (BRL)", "1000000");
    fireEvent.change(within(dialog).getByLabelText(/Taxa anual/), { target: { value: "10,00" } });
    type(dialog, "Data de início", "2026-01-05");
    type(dialog, "Data de vencimento", "2027-01-05");
    fireEvent.click(within(dialog).getByRole("button", { name: "Salvar CDB" }));

    await waitFor(() => expect(sentBody(`${API}/cdbs`)).toMatchObject({ product: "LCA", annualRate: "0.1000" }));
  });

  it("cadastra lote de FII informando o tipo do ativo", async () => {
    routes[`POST ${API}/stocks`] = () => json(201, { id: "lot-9" });
    renderHub();

    const dialog = await open("Cadastrar ação");
    type(dialog, "Tipo do ativo", "FII");
    type(dialog, "Ticker B3", "MXRF11");
    type(dialog, "Quantidade", "10");
    type(dialog, "Preço unitário (BRL)", "1000");
    type(dialog, "Data de compra", "2026-01-15");
    fireEvent.click(within(dialog).getByRole("button", { name: "Salvar ação" }));

    await waitFor(() => expect(sentBody(`${API}/stocks`)).toMatchObject({ ticker: "MXRF11", assetType: "FII" }));
  });

  it("cadastra e exclui provento", async () => {
    const saved = {
      id: "i-1",
      ticker: "ITUB4",
      type: "JCP",
      paymentDate: "2026-01-05",
      grossAmount: money("100.00"),
      incomeTax: money("17.50"),
      netAmount: money("82.50"),
    };
    routes[`POST ${API}/incomes`] = () => {
      routes[`GET ${API}/incomes`] = () => json(200, [saved]);
      return json(201, saved);
    };
    routes[`DELETE ${API}/incomes/i-1`] = () => new Response(null, { status: 204 });
    renderHub();

    const dialog = await open("Cadastrar provento");
    type(dialog, "Ticker B3", "ITUB4");
    type(dialog, "Tipo", "JCP");
    type(dialog, "Data de pagamento", "2026-01-05");
    type(dialog, "Valor bruto (BRL)", "10000");
    fireEvent.click(within(dialog).getByRole("button", { name: "Salvar provento" }));

    const incomes = await region("Proventos");
    expect(await within(incomes).findByText(/82,50/)).toBeDefined();
    fireEvent.click(within(incomes).getByRole("button", { name: /excluir provento/i }));
    fireEvent.click(screen.getByRole("button", { name: "Excluir" }));
    await waitFor(() =>
      expect(mockRequest).toHaveBeenCalledWith(`${API}/incomes/i-1`, { method: "DELETE" }),
    );
  });
});

describe("CarteiraPage — carregamento", () => {
  it("avisa que proventos e evolução estão carregando até a resposta", async () => {
    const answer = mockRequest.getMockImplementation()!;
    let release = () => {};
    const gate = new Promise<void>((resolve) => (release = resolve));
    mockRequest.mockImplementation(async (url: string, init?: { method?: string }) => {
      if (/\/(incomes|evolution)$/.test(url)) await gate;
      return answer(url, init);
    });
    renderHub();

    expect(await screen.findByText("Carregando proventos…")).toBeDefined();
    expect(screen.getByText("Carregando evolução…")).toBeDefined();

    release();
    expect(await region("Proventos")).toBeDefined();
    expect(await region("Evolução patrimonial")).toBeDefined();
    expect(screen.queryByText(/Carregando (proventos|evolução)/)).toBeNull();
  });
});

describe("CarteiraPage — líquido, comparação e evolução", () => {
  it("mostra bruto e líquido rotulados como estimativa", async () => {
    renderHub();

    const treasury = await region("Tesouro Direto");
    expect(within(treasury).getAllByText(/20\.825,00/).length).toBeGreaterThan(0);
    expect(within(treasury).getAllByText(/estimativa|estimado/i).length).toBeGreaterThan(0);
    expect(screen.getAllByText(/22\.911,00/).length).toBeGreaterThan(0);
  });

  it("compara na ordem do pedido, sem destacar nem recomendar", async () => {
    const result = (product: string, net: string) => ({
      product,
      grossValue: money("11250.00"),
      iof: money("0.00"),
      incomeTax: money("218.75"),
      netValue: money(net),
    });
    routes[`POST ${API}/comparisons`] = () => json(200, { items: [result("CDB", "11031.25")] });
    renderHub();

    const comparison = await region("Comparar produtos");
    type(comparison, "Valor a aplicar (BRL)", "1000000");
    type(comparison, "Prazo (dias)", "365");
    fireEvent.change(within(comparison).getByLabelText(/Taxa anual/), { target: { value: "12,50" } });
    fireEvent.click(within(comparison).getByRole("button", { name: "Comparar" }));

    expect(await within(comparison).findByText(/11\.031,25/)).toBeDefined();
    expect(sentBody(`${API}/comparisons`)).toEqual({
      amount: money("10000.00"),
      days: 365,
      items: [{ product: "CDB", indexer: "PREFIXED", annualRate: "0.1250" }],
    });
    expect(comparison.textContent).not.toMatch(/melhor|recomend|vale mais a pena/i);
  });

  it("mostra a evolução em texto e explica que o histórico começa na implantação", async () => {
    renderHub();

    const evolution = await region("Evolução patrimonial");
    expect(await within(evolution).findByText(/11\/2026|novembro de 2026/i)).toBeDefined();
    expect(within(evolution).getByText(/histórico começa/i)).toBeDefined();
  });

  it("com premium negado mantém o bruto e informa a indisponibilidade", async () => {
    const denied = () => json(403, { code: "PREMIUM_REQUIRED", title: "Recurso premium" });
    const noNet = { iof: null, incomeTax: null, netValue: null };
    routes[`GET ${API}/summary`] = () =>
      json(200, { ...summary, totalNet: null, treasuries: [{ ...summary.treasuries[0], ...noNet }] });
    routes[`GET ${API}/evolution`] = denied;
    routes[`POST ${API}/comparisons`] = denied;
    renderHub();

    const treasury = await region("Tesouro Direto");
    expect(within(treasury).getAllByText(/21\.000,00/).length).toBeGreaterThan(0);
    expect(within(treasury).getByText(/não está disponível|premium/i)).toBeDefined();
    expect(within(await region("Evolução patrimonial")).getByText(/não está disponível|premium/i)).toBeDefined();

    const comparison = await region("Comparar produtos");
    type(comparison, "Valor a aplicar (BRL)", "1000000");
    type(comparison, "Prazo (dias)", "365");
    fireEvent.change(within(comparison).getByLabelText(/Taxa anual/), { target: { value: "12,50" } });
    fireEvent.click(within(comparison).getByRole("button", { name: "Comparar" }));
    expect(await within(comparison).findByText(/não está disponível|premium/i)).toBeDefined();
  });
});
