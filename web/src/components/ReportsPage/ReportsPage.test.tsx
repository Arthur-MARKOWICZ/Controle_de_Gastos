import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../../lib/api";
import { ReportsPage } from "./ReportsPage";

const downloadReport = vi.fn().mockResolvedValue({ blob: new Blob(["relatorio"]), filename: "gastos.csv" });

vi.mock("../../auth/auth-context", () => ({ useAuth: () => ({ client: {} }) }));
vi.mock("../../lib/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/api")>()),
  createApiClient: () => ({ downloadReport }),
}));
vi.mock("../AppShell/AppShell", () => ({ AppShell: ({ children }: { children: React.ReactNode }) => <main>{children}</main> }));

afterEach(() => {
  cleanup();
  downloadReport.mockClear();
  vi.restoreAllMocks();
});

describe("ReportsPage", () => {
  it("baixa o relatório escolhido com as datas e o formato informados", async () => {
    vi.stubGlobal("URL", { createObjectURL: vi.fn(() => "blob:test"), revokeObjectURL: vi.fn() });
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => undefined);
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    fireEvent.change(screen.getByLabelText("Tipo de relatório"), { target: { value: "expenses-by-purpose" } });
    fireEvent.change(screen.getByLabelText("Data inicial"), { target: { value: "2026-01-10" } });
    fireEvent.change(screen.getByLabelText("Data final"), { target: { value: "2026-01-20" } });
    fireEvent.change(screen.getByLabelText("Formato"), { target: { value: "csv" } });
    fireEvent.click(screen.getByRole("button", { name: "Gerar relatório" }));

    await waitFor(() => expect(downloadReport).toHaveBeenCalledWith("expenses-by-purpose", "2026-01-10", "2026-01-20", "csv"));
  });

  it("usa o cabeçalho compartilhado e o botão compartilhado", () => {
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    const h1 = screen.getAllByRole("heading", { level: 1 });
    expect(h1).toHaveLength(1);
    expect(h1[0].textContent).toBe("Relatórios");
    expect(screen.getByRole("button", { name: "Gerar relatório" })).toBeDefined();
  });

  it("bloqueia relatório mensal com mês parcial e mostra a mensagem", () => {
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    fireEvent.change(screen.getByLabelText("Tipo de relatório"), { target: { value: "limit-exceeded-months" } });
    fireEvent.change(screen.getByLabelText("Data inicial"), { target: { value: "2026-01-02" } });

    expect(screen.getByText("Relatórios mensais exigem início no primeiro dia e término no último dia do mês.")).toBeDefined();
    expect(screen.getByRole("button", { name: "Gerar relatório" }).hasAttribute("disabled")).toBe(true);
  });

  it("relatório mensal aceita fevereiro bissexto inteiro", async () => {
    vi.stubGlobal("URL", { createObjectURL: vi.fn(() => "blob:test"), revokeObjectURL: vi.fn() });
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => undefined);
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    fireEvent.change(screen.getByLabelText("Tipo de relatório"), { target: { value: "goals-below-target" } });
    fireEvent.change(screen.getByLabelText("Data inicial"), { target: { value: "2028-02-01" } });
    fireEvent.change(screen.getByLabelText("Data final"), { target: { value: "2028-02-29" } });
    fireEvent.click(screen.getByRole("button", { name: "Gerar relatório" }));

    await waitFor(() => expect(downloadReport).toHaveBeenCalledWith("goals-below-target", "2028-02-01", "2028-02-29", "xlsx"));
    expect(await screen.findByText("Relatório gerado. O download deve começar em instantes.")).toBeDefined();
  });

  it("período invertido mostra a mensagem e não chama a API mesmo enviando o formulário", () => {
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    fireEvent.change(screen.getByLabelText("Data inicial"), { target: { value: "2026-03-10" } });
    fireEvent.change(screen.getByLabelText("Data final"), { target: { value: "2026-03-01" } });
    fireEvent.submit(screen.getByRole("button", { name: "Gerar relatório" }).closest("form")!);

    expect(screen.getByText("A data inicial deve ser anterior ou igual à data final.")).toBeDefined();
    expect(downloadReport).not.toHaveBeenCalled();
  });

  it("relatório mensal terminando antes do último dia não chama a API", () => {
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    fireEvent.change(screen.getByLabelText("Tipo de relatório"), { target: { value: "limit-exceeded-months" } });
    fireEvent.change(screen.getByLabelText("Data inicial"), { target: { value: "2026-01-01" } });
    fireEvent.change(screen.getByLabelText("Data final"), { target: { value: "2026-01-30" } });
    fireEvent.submit(screen.getByRole("button", { name: "Gerar relatório" }).closest("form")!);

    expect(downloadReport).not.toHaveBeenCalled();
  });

  it("data final apagada mostra a mensagem de período inválido e desabilita o envio", () => {
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    fireEvent.change(screen.getByLabelText("Data final"), { target: { value: "" } });

    expect(screen.getByText("A data inicial deve ser anterior ou igual à data final.")).toBeDefined();
    expect(screen.getByRole("button", { name: "Gerar relatório" }).hasAttribute("disabled")).toBe(true);
  });

  it("falha da API mostra a mensagem de erro e não inicia download", async () => {
    const createObjectURL = vi.fn(() => "blob:test");
    vi.stubGlobal("URL", { createObjectURL, revokeObjectURL: vi.fn() });
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => undefined);
    downloadReport.mockRejectedValueOnce(new Error("500"));
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    fireEvent.change(screen.getByLabelText("Data inicial"), { target: { value: "2026-01-10" } });
    fireEvent.change(screen.getByLabelText("Data final"), { target: { value: "2026-01-20" } });
    fireEvent.click(screen.getByRole("button", { name: "Gerar relatório" }));

    expect(await screen.findByText("Não foi possível gerar o relatório. Revise o período e tente novamente.")).toBeDefined();
    expect(createObjectURL).not.toHaveBeenCalled();
    expect(click).not.toHaveBeenCalled();
  });
});

describe("ReportsPage — resumo por período e apoio ao IR", () => {
  const aviso = "Este relatório é um apoio à declaração e não substitui os informes de rendimentos do banco, da corretora ou da fonte pagadora. Ele contém apenas o que você registrou no app. As vendas só reduzem as posições, sem apurar ganho nem imposto. Não inclui imposto retido, CNPJ das fontes nem itens excluídos. Ações, FIIs, Fiagros e Tesouro aparecem pelo custo de compra, proventos pelo valor bruto, e os rendimentos de CDB, LCI, LCA e poupança são estimativas.";

  const choose = (value: string) => fireEvent.change(screen.getByLabelText("Tipo de relatório"), { target: { value } });
  const formats = () => Array.from((screen.getByLabelText("Formato") as HTMLSelectElement).options, (o) => o.value).sort();

  it("mostra só os formatos válidos para cada tipo", () => {
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    expect(formats()).toEqual(["csv", "xlsx"]);
    choose("period-summary");
    expect(formats()).toEqual(["pdf", "xlsx"]);
    choose("tax-support");
    expect(formats()).toEqual(["pdf", "xlsx"]);
    choose("goals-below-target");
    expect(formats()).toEqual(["csv", "xlsx"]);
  });

  it("apoio ao IR pede ano em vez de datas e baixa o PDF", async () => {
    vi.stubGlobal("URL", { createObjectURL: vi.fn(() => "blob:test"), revokeObjectURL: vi.fn() });
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => undefined);
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    choose("tax-support");
    expect(screen.queryByLabelText("Data inicial")).toBeNull();
    expect(screen.queryByLabelText("Data final")).toBeNull();
    fireEvent.change(screen.getByLabelText("Ano"), { target: { value: "2025" } });
    fireEvent.change(screen.getByLabelText("Formato"), { target: { value: "pdf" } });
    fireEvent.click(screen.getByRole("button", { name: "Gerar relatório" }));

    await waitFor(() => expect(downloadReport).toHaveBeenCalledWith("tax-support", "2025-01-01", "2025-12-31", "pdf"));
    await waitFor(() => expect(click).toHaveBeenCalled());
  });

  it("mostra o aviso de limitação, acessível e antes do botão, só no apoio ao IR", () => {
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);
    expect(screen.queryByText(aviso)).toBeNull();

    choose("tax-support");

    const notice = screen.getByText(aviso);
    expect(notice.closest('[aria-hidden="true"], [hidden]')).toBeNull();
    const button = screen.getByRole("button", { name: "Gerar relatório" });
    expect(notice.compareDocumentPosition(button) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it("informa que o relatório é do plano pago quando a API responde PREMIUM_REQUIRED", async () => {
    downloadReport.mockRejectedValueOnce(new ApiError(403, "PREMIUM_REQUIRED", "", ""));
    render(<ReportsPage email="pessoa@example.com" onLogout={vi.fn()} />);

    choose("period-summary");
    fireEvent.click(screen.getByRole("button", { name: "Gerar relatório" }));

    expect(await screen.findByText(/plano pago/i)).toBeDefined();
  });
});
