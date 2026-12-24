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
const CHANGE = `${API}/stocks/tickers/MXRF11/asset-type`;

const position = (ticker: string) => ({
  ticker,
  quantity: 10,
  averagePrice: money("10.00"),
  acquisitionCost: money("100.00"),
  currentValue: money("110.00"),
  pnl: money("10.00"),
  quotedAt: "2026-11-26T20:00:00Z",
  lots: [
    {
      id: `${ticker}-1`,
      quantity: 10,
      unitPrice: money("10.00"),
      acquisitionCost: money("100.00"),
      purchaseDate: "2026-01-05",
      currentValue: money("110.00"),
      pnl: money("10.00"),
    },
  ],
});

const summary = (classes: { stocks?: string[]; fiis?: string[]; fiagros?: string[] }) => ({
  complete: true,
  totalCost: money("100.00"),
  totalCurrent: money("110.00"),
  totalPnl: money("10.00"),
  totalNet: money("110.00"),
  totalIncome: money("0.00"),
  stocks: (classes.stocks ?? []).map(position),
  fiis: (classes.fiis ?? []).map(position),
  fiagros: (classes.fiagros ?? []).map(position),
  cdbs: [],
  treasuries: [],
  savings: [],
});

const zero = { cost: money("0.00"), current: money("0.00") };

let routes: Record<string, () => Response>;
const withSummary = (classes: Parameters<typeof summary>[0]) => {
  routes[`GET ${API}/summary`] = () => json(200, summary(classes));
};

beforeEach(() => {
  routes = {
    [`GET ${API}/incomes`]: () => json(200, []),
    [`GET ${API}/evolution`]: () => json(200, []),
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
const sentBody = (url: string, method: string) =>
  JSON.parse(mockRequest.mock.calls.find(([u, init]) => u === url && init?.method === method)![1].body as string);

describe("CarteiraPage — Fiagros e classe do ativo", () => {
  it("mostra cada ticker só no grupo da sua classe", async () => {
    withSummary({ stocks: ["PETR4"], fiis: ["HGLG11"], fiagros: ["SNAG11"] });
    renderHub();

    const groups = { Ações: "PETR4", FIIs: "HGLG11", Fiagros: "SNAG11" };
    for (const [name, ticker] of Object.entries(groups)) {
      const group = await region(name);
      for (const other of Object.values(groups)) {
        expect(within(group).queryByText(other) !== null).toBe(other === ticker);
      }
    }
  });

  it("carteira só com Fiagro não mostra o estado vazio nem grupos vazios", async () => {
    withSummary({ fiagros: ["SNAG11"] });
    renderHub();

    expect(within(await region("Fiagros")).getByText("SNAG11")).toBeDefined();
    expect(screen.queryByText(/ainda não há posições/i)).toBeNull();
    expect(screen.queryByRole("region", { name: "Ações" })).toBeNull();
    expect(screen.queryByRole("region", { name: "FIIs" })).toBeNull();
  });

  it("cadastra um lote como Fiagro e ele aparece no grupo Fiagros", async () => {
    withSummary({});
    routes[`POST ${API}/stocks`] = () => {
      withSummary({ fiagros: ["SNAG11"] });
      return json(201, { id: "lot-9" });
    };
    renderHub();

    const dialog = await open("Cadastrar ação");
    type(dialog, "Tipo do ativo", "FIAGRO");
    type(dialog, "Ticker B3", "SNAG11");
    type(dialog, "Quantidade", "10");
    type(dialog, "Preço unitário (BRL)", "1000");
    type(dialog, "Data de compra", "2026-01-15");
    fireEvent.click(within(dialog).getByRole("button", { name: "Salvar ação" }));

    expect(within(await region("Fiagros")).getByText("SNAG11")).toBeDefined();
    expect(sentBody(`${API}/stocks`, "POST")).toMatchObject({ ticker: "SNAG11", assetType: "FIAGRO" });
  });

  it("só mudar o select não envia PUT; o botão aparece enquanto o valor difere", async () => {
    withSummary({ stocks: ["MXRF11"] });
    renderHub();

    const select = await screen.findByLabelText("Classe de MXRF11");
    const saveButton = () => screen.queryByRole("button", { name: "Salvar classe de MXRF11" });
    expect(saveButton()).toBeNull();
    fireEvent.change(select, { target: { value: "FII" } });
    fireEvent.change(select, { target: { value: "FIAGRO" } });
    expect(saveButton()).not.toBeNull();
    fireEvent.change(select, { target: { value: "STOCK" } });
    expect(saveButton()).toBeNull();
    expect(mockRequest.mock.calls.some(([, init]) => init?.method === "PUT")).toBe(false);
  });

  it("altera a classe e a posição passa para o novo grupo", async () => {
    withSummary({ stocks: ["MXRF11"] });
    routes[`PUT ${CHANGE}`] = () => {
      withSummary({ fiis: ["MXRF11"] });
      return new Response(null, { status: 204 });
    };
    renderHub();

    fireEvent.change(await screen.findByLabelText("Classe de MXRF11"), { target: { value: "FII" } });
    fireEvent.click(screen.getByRole("button", { name: "Salvar classe de MXRF11" }));

    expect(within(await region("FIIs")).getByText("MXRF11")).toBeDefined();
    await waitFor(() => expect(screen.queryByRole("region", { name: "Ações" })).toBeNull());
    expect(sentBody(CHANGE, "PUT")).toEqual({ assetType: "FII" });
  });

  it("se a API recusa a alteração, mostra o erro e mantém o grupo", async () => {
    withSummary({ stocks: ["MXRF11"] });
    routes[`PUT ${CHANGE}`] = () =>
      json(400, { code: "INVALID_REQUEST", title: "Requisição inválida", detail: "Classe recusada" });
    renderHub();

    fireEvent.change(await screen.findByLabelText("Classe de MXRF11"), { target: { value: "FIAGRO" } });
    fireEvent.click(screen.getByRole("button", { name: "Salvar classe de MXRF11" }));

    expect(await screen.findByText(/Classe recusada|Não foi possível/)).toBeDefined();
    expect(within(await region("Ações")).getByText("MXRF11")).toBeDefined();
    expect(screen.queryByRole("region", { name: "Fiagros" })).toBeNull();
    expect((screen.getByLabelText("Classe de MXRF11") as HTMLSelectElement).value).toBe("STOCK");
  });

  it("inclui a coluna Fiagros na evolução mensal", async () => {
    withSummary({});
    routes[`GET ${API}/evolution`] = () =>
      json(200, [
        {
          month: "2026-11",
          complete: true,
          fixedIncome: zero,
          treasury: zero,
          savings: zero,
          stocks: zero,
          fiis: zero,
          fiagros: { cost: money("1000.00"), current: money("1100.00") },
        },
      ]);
    renderHub();

    const evolution = await region("Evolução patrimonial");
    expect(within(evolution).getByRole("columnheader", { name: "Fiagros" })).toBeDefined();
    expect(within(evolution).getAllByText(/1\.100,00/).length).toBeGreaterThan(0);
  });

  it("rotula o provento como Rendimento de FII/Fiagro", async () => {
    withSummary({});
    renderHub();

    const dialog = await open("Cadastrar provento");

    expect(within(dialog).getByRole("option", { name: "Rendimento de FII/Fiagro" })).toBeDefined();
  });
});
