import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "../../lib/api";
import { todaySaoPaulo } from "../../lib/dates";
import { ToastProvider } from "../ui/ToastProvider";
import { ImportPage } from "./ImportPage";

const api = vi.hoisted(() => ({
  previewStatementImport: vi.fn(),
  confirmStatementImport: vi.fn(),
  getEnvelopes: vi.fn(),
}));

vi.mock("../../auth/auth-context", () => ({ useAuth: () => ({ client: {} }) }));
vi.mock("../../lib/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/api")>()),
  createApiClient: () => api,
}));
vi.mock("../AppShell/AppShell", () => ({ AppShell: ({ children }: { children: React.ReactNode }) => <main>{children}</main> }));

const envelope = (id: string, name: string, role = "OWNER", archivedAt: string | null = null) =>
  ({ id, name, role, archivedAt });

const line = (description: string, status: string, over: Record<string, unknown> = {}) => ({
  fingerprint: `fp-${description}`,
  occurredAt: todaySaoPaulo(),
  amount: "10.00",
  description,
  envelopeId: "env-sem",
  status,
  reason: status === "REJECTED" ? "Valor inválido" : null,
  ...over,
});

const file = new File(["data;descrição;valor"], "extrato.csv", { type: "text/csv" });

beforeEach(() => {
  api.getEnvelopes.mockResolvedValue([
    envelope("env-sem", "Sem categoria"),
    envelope("env-food", "Alimentação"),
    envelope("env-other", "Alheia", "PARTICIPANT"),
    envelope("env-old", "Arquivada", "OWNER", "2026-01-01T00:00:00Z"),
  ]);
  api.previewStatementImport.mockResolvedValue({
    lines: [
      line("Mercado", "NEW"),
      line("Padaria", "NEW"),
      line("Talvez", "POSSIBLE_DUPLICATE"),
      line("Repetida", "ALREADY_IMPORTED"),
      line("Salário", "IGNORED"),
      line("Quebrada", "REJECTED"),
    ],
  });
  api.confirmStatementImport.mockResolvedValue({ created: 2, skipped: 0 });
});

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

function renderPage() {
  render(
    <ToastProvider>
      <ImportPage email="pessoa@example.com" onLogout={vi.fn()} />
    </ToastProvider>,
  );
}

async function sendFile(source = "STATEMENT") {
  fireEvent.change(screen.getByLabelText("Arquivo"), { target: { files: [file] } });
  fireEvent.change(screen.getByLabelText("Tipo de arquivo"), { target: { value: source } });
  fireEvent.click(screen.getByRole("button", { name: "Pré-visualizar" }));
}

const checkbox = (description: string) =>
  screen.getByRole("checkbox", { name: `Importar ${description}` }) as HTMLInputElement;

describe("ImportPage", () => {
  it("envia o arquivo com o tipo escolhido e não grava antes de confirmar", async () => {
    renderPage();

    await sendFile("CARD");

    await screen.findByRole("checkbox", { name: "Importar Mercado" });
    expect(api.previewStatementImport).toHaveBeenCalledWith(file, "CARD");
    expect(api.confirmStatementImport).not.toHaveBeenCalled();
  });

  it("marca as novas, desmarca possíveis duplicatas e bloqueia as demais", async () => {
    renderPage();
    await sendFile();
    await screen.findByRole("checkbox", { name: "Importar Mercado" });

    expect(checkbox("Mercado").checked).toBe(true);
    expect(checkbox("Talvez").checked).toBe(false);
    expect(checkbox("Talvez").disabled).toBe(false);
    for (const blocked of ["Repetida", "Salário", "Quebrada"]) {
      const box = screen.queryByRole("checkbox", { name: `Importar ${blocked}` }) as HTMLInputElement | null;
      expect(box === null || (box.disabled && !box.checked), blocked).toBe(true);
    }
    expect(screen.getByText(/Valor inválido/)).toBeDefined();
  });

  it("oferece somente verbas próprias ativas", async () => {
    renderPage();
    await sendFile();
    const select = await screen.findByRole("combobox", { name: "Verba de Mercado" });

    await waitFor(() => expect([...select.querySelectorAll("option")].map((o) => o.textContent))
      .toEqual(["Sem categoria", "Alimentação"]));
  });

  it("confirma as linhas marcadas com a verba trocada e informa quantos foram criados", async () => {
    renderPage();
    await sendFile();
    const select = await screen.findByRole("combobox", { name: "Verba de Mercado" });
    await screen.findAllByRole("option", { name: "Alimentação" });

    fireEvent.change(select, { target: { value: "env-food" } });
    fireEvent.click(screen.getByRole("button", { name: /^Confirmar/ }));

    await waitFor(() => expect(api.confirmStatementImport).toHaveBeenCalledTimes(1));
    const base = { occurredAt: todaySaoPaulo(), amount: "10.00" };
    expect(api.confirmStatementImport).toHaveBeenCalledWith([
      { ...base, fingerprint: "fp-Mercado", description: "Mercado", envelopeId: "env-food" },
      { ...base, fingerprint: "fp-Padaria", description: "Padaria", envelopeId: "env-sem" },
    ]);
    expect((await screen.findAllByText(/2 gastos criados/i)).length).toBeGreaterThan(0);
    expect(screen.getByRole("link", { name: /histórico/i }).getAttribute("href")).toMatch(/^\/(historico|gastos)$/);
  });

  it("avisa que saldos acumulados podem mudar só com linha antiga marcada", async () => {
    api.previewStatementImport.mockResolvedValue({
      lines: [line("Antiga", "NEW", { occurredAt: "2020-01-10" }), line("Atual", "NEW")],
    });
    renderPage();
    await sendFile();
    await screen.findByRole("checkbox", { name: "Importar Antiga" });

    expect(screen.getByText(/saldos acumulados/i)).toBeDefined();
    fireEvent.click(checkbox("Antiga"));
    expect(screen.queryByText(/saldos acumulados/i)).toBeNull();
  });

  it("mostra o motivo da recusa e permite escolher outro arquivo", async () => {
    api.previewStatementImport.mockRejectedValueOnce(
      new ApiError(400, "IMPORT_INVALID", "Formato de arquivo não reconhecido", "Arquivo inválido"),
    );
    renderPage();
    await sendFile();

    expect((await screen.findAllByText(/Formato de arquivo não reconhecido/)).length).toBeGreaterThan(0);

    await sendFile();
    expect(await screen.findByRole("checkbox", { name: "Importar Mercado" })).toBeDefined();
  });
});
