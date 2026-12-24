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

const base = "/api/v1/investments/stocks/import";
const mockRequest = vi.fn();
const mockClient = { request: mockRequest };

vi.mock("../../auth/auth-context", () => ({ useAuth: () => ({ client: mockClient }) }));

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

const brl = (amount: string) => ({ amount, currency: "BRL" });

const summary = {
  complete: true,
  totalCost: brl("0.00"),
  totalCurrent: brl("0.00"),
  totalPnl: brl("0.00"),
  stocks: [],
  cdbs: [],
};

const line = (row: number, ticker: string, status: string, reason: string | null = null) => ({
  row,
  status,
  reason,
  ticker,
  quantity: 10,
  unitPrice: brl("30.00"),
  purchaseDate: "2026-09-01",
  assetType: "STOCK",
});

const preview = {
  lines: [
    line(2, "PETR4", "NEW"),
    line(3, "VALE3", "DUPLICATE"),
    line(4, "ITUB4", "REJECTED", "A data da compra não pode ser futura"),
  ],
};

let previewReply: () => Response;
let confirmReply: () => Response;

beforeEach(() => {
  previewReply = () => json(200, preview);
  confirmReply = () => json(200, { created: 2, skipped: 0 });
  mockRequest.mockImplementation((url: string) => {
    if (url === `${base}/template`) return Promise.resolve(new Response("PK", { status: 200 }));
    if (url === `${base}/preview`) return Promise.resolve(previewReply());
    if (url === base) return Promise.resolve(confirmReply());
    if (url.endsWith("/summary")) return Promise.resolve(json(200, summary));
    return Promise.resolve(json(200, []));
  });
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
  vi.unstubAllGlobals();
});

const calls = (url: string) => mockRequest.mock.calls.filter(([called]) => called === url);

async function openDialog() {
  render(
    <ThemeProvider>
      <CarteiraPage email="titular@example.com" onLogout={vi.fn()} />
    </ThemeProvider>,
  );
  const empty = await screen.findByRole("region", { name: "Carteira vazia" });
  fireEvent.click(within(empty).getByRole("button", { name: "Importar" }));
  return screen.getByRole("dialog", { name: /importar/i });
}

const file = new File(["x"], "carteira.xlsx");

function sendFile(dialog: HTMLElement) {
  fireEvent.change(within(dialog).getByLabelText("Arquivo"), { target: { files: [file] } });
  fireEvent.click(within(dialog).getByRole("button", { name: "Pré-visualizar" }));
}

const checkbox = (row: number) =>
  screen.getByRole("checkbox", { name: new RegExp(`linha ${row}\\b`) }) as HTMLInputElement;

const confirmButton = (count: number) =>
  screen.getByRole("button", { name: new RegExp(`^Confirmar ${count} lote`) });

describe("CarteiraPage — importar planilha", () => {
  it("oferece Importar no hub e no estado vazio", async () => {
    await openDialog();

    expect(screen.getAllByRole("button", { name: "Importar", hidden: true }).length).toBe(2);
  });

  it("mostra os passos, o aviso sobre senha, o download do modelo e a escolha de arquivo", async () => {
    const dialog = await openDialog();

    expect(within(dialog).getAllByRole("listitem").length).toBeGreaterThanOrEqual(5);
    expect(dialog.textContent).toMatch(/investidor\.b3\.com\.br/);
    expect(dialog.textContent).toMatch(/12 meses/);
    expect(dialog.textContent).toMatch(/não pedimos.*senha.*B3.*corretora/i);
    expect(within(dialog).getByRole("button", { name: "Baixar modelo" })).toBeDefined();
    expect(within(dialog).getByLabelText("Arquivo").getAttribute("accept")).toContain(".xlsx");
  });

  it("baixa o modelo pela API autenticada", async () => {
    const createObjectURL = vi.fn(() => "blob:test");
    vi.stubGlobal("URL", { createObjectURL, revokeObjectURL: vi.fn() });
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => undefined);
    const dialog = await openDialog();

    fireEvent.click(within(dialog).getByRole("button", { name: "Baixar modelo" }));

    await waitFor(() => expect(click).toHaveBeenCalled());
    expect(calls(`${base}/template`)).toHaveLength(1);
    expect(createObjectURL).toHaveBeenCalled();
  });

  it("marca as novas, desmarca duplicadas e não deixa marcar rejeitadas, sem gravar", async () => {
    sendFile(await openDialog());

    await waitFor(() => expect(checkbox(2).checked).toBe(true));
    expect(checkbox(3).checked).toBe(false);
    expect(checkbox(3).disabled).toBe(false);
    expect(screen.getByRole("dialog", { name: /importar/i }).textContent).toMatch(/duplicad/i);
    expect(screen.getByText(/A data da compra não pode ser futura/)).toBeDefined();
    const rejected = screen.queryByRole("checkbox", { name: /linha 4\b/ }) as HTMLInputElement | null;
    expect(rejected === null || (rejected.disabled && !rejected.checked)).toBe(true);
    expect(calls(base)).toHaveLength(0);
  });

  it("confirma as linhas marcadas, com aceite só na duplicada, e atualiza o resumo", async () => {
    sendFile(await openDialog());
    await waitFor(() => expect(checkbox(2).checked).toBe(true));
    const summariesBefore = calls("/api/v1/investments/summary").length;

    fireEvent.click(checkbox(3));
    fireEvent.click(confirmButton(2));

    expect((await screen.findAllByText(/2 lotes criados/i)).length).toBeGreaterThanOrEqual(1);
    const [, init] = calls(base)[0];
    expect(JSON.parse(init.body).lines).toEqual(
      ["PETR4", "VALE3"].map((ticker) => ({
        ticker,
        quantity: 10,
        unitPrice: brl("30.00"),
        purchaseDate: "2026-09-01",
        assetType: "STOCK",
        acceptDuplicate: ticker === "VALE3",
      })),
    );
    await waitFor(() =>
      expect(calls("/api/v1/investments/summary").length).toBeGreaterThan(summariesBefore),
    );
  });

  it("duplicada desmarcada vai só para o casamento (matchOnly), sem poder ser criada", async () => {
    previewReply = () => json(200, { lines: [line(2, "PETR4", "DUPLICATE"), line(3, "PETR4", "NEW")] });
    confirmReply = () => json(200, { created: 1, skipped: 0 });
    sendFile(await openDialog());
    await waitFor(() => expect(checkbox(3).checked).toBe(true));

    fireEvent.click(confirmButton(1));

    expect((await screen.findAllByText("1 lote criado.")).length).toBeGreaterThanOrEqual(1);
    const sent = JSON.parse(calls(base)[0][1].body).lines;
    expect(sent.map((l: { acceptDuplicate: boolean; matchOnly?: boolean }) => [l.acceptDuplicate, !!l.matchOnly]))
      .toEqual([[false, true], [false, false]]);
  });

  it("sem linha marcada não permite confirmar", async () => {
    sendFile(await openDialog());
    await waitFor(() => expect(checkbox(2).checked).toBe(true));

    fireEvent.click(checkbox(2));

    expect((confirmButton(0) as HTMLButtonElement).disabled).toBe(true);
  });

  it("desabilita a confirmação enquanto envia", async () => {
    sendFile(await openDialog());
    await waitFor(() => expect(checkbox(2).checked).toBe(true));
    mockRequest.mockImplementation(() => new Promise<Response>(() => undefined));

    const button = confirmButton(1) as HTMLButtonElement;
    fireEvent.click(button);

    await waitFor(() => expect(button.disabled).toBe(true));
  });

  it("mostra o motivo da recusa e permite escolher outro arquivo", async () => {
    previewReply = () => json(400, { code: "IMPORT_INVALID", title: "Arquivo inválido", detail: "Falta a coluna ticker" });
    const dialog = await openDialog();
    sendFile(dialog);
    expect(await within(dialog).findByText(/Falta a coluna ticker/)).toBeDefined();

    previewReply = () => json(200, preview);
    sendFile(dialog);

    await waitFor(() => expect(checkbox(2).checked).toBe(true));
    expect(within(dialog).queryByText(/Falta a coluna ticker/)).toBeNull();
  });

  it("falha na confirmação mantém a prévia para tentar de novo", async () => {
    confirmReply = () => json(400, { code: "INVALID_REQUEST", title: "Requisição inválida", detail: "Quantidade inválida" });
    sendFile(await openDialog());
    await waitFor(() => expect(checkbox(2).checked).toBe(true));

    fireEvent.click(confirmButton(1));

    expect(await screen.findByText(/Quantidade inválida/)).toBeDefined();
    expect(checkbox(2).checked).toBe(true);
  });

  it("fecha com Esc sem gravar", async () => {
    const dialog = (await openDialog()) as HTMLDialogElement;

    fireEvent(dialog, new Event("cancel", { cancelable: true }));

    await waitFor(() => expect(dialog.open).toBe(false));
    expect(calls(base)).toHaveLength(0);
  });
});
