import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthError, type AgentSession, type AuthClient } from "../../auth/auth-client";
import { AgentsPage } from "./AgentsPage";

afterEach(cleanup);

beforeAll(() => {
  HTMLDialogElement.prototype.showModal = vi.fn(function (this: HTMLDialogElement) {
    this.open = true;
  });
  HTMLDialogElement.prototype.close = vi.fn(function (this: HTMLDialogElement) {
    this.open = false;
  });
});

const NOW = new Date("2026-12-20T12:00:00Z");
const REQUEST = {
  label: "Cursor em notebook",
  requestedAt: new Date(NOW.getTime() - 40_000).toISOString(),
  expiresAt: new Date(NOW.getTime() + 560_000).toISOString(),
};

beforeEach(() => {
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(NOW);
});
afterEach(() => vi.useRealTimers());

function fakeClient(overrides: Partial<Record<keyof AuthClient, unknown>> = {}): AuthClient {
  return {
    apiBaseUrl: "https://gastos.example.com",
    agentPairing: vi.fn().mockResolvedValue(REQUEST),
    approveAgent: vi.fn().mockResolvedValue(undefined),
    denyAgent: vi.fn().mockResolvedValue(undefined),
    agentSessions: vi.fn().mockResolvedValue([]),
    revokeAgent: vi.fn().mockResolvedValue(undefined),
    ...overrides,
  } as unknown as AuthClient;
}

function renderPage(client: AuthClient, initialCode: string | null = null) {
  return render(<AgentsPage client={client} email="ana@example.com" initialCode={initialCode} onLogout={vi.fn()} />);
}

const session = (id: string, label: string): AgentSession => ({
  id, label, createdAt: "2026-12-12T10:00:00Z", lastUsedAt: "2026-12-20T09:00:00Z",
});

describe("AgentsPage - autorizar agente", () => {
  it("abre pelo link com o código, mostra o pedido e o que o agente pode e não pode", async () => {
    const client = fakeClient();
    renderPage(client, "abcd-2345");

    await screen.findByText("Cursor em notebook");

    expect(client.agentPairing).toHaveBeenCalledWith("ABCD-2345");
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Autorizar agente");
    expect(screen.getByText("ABCD-2345")).toBeDefined();
    expect(screen.getByText("há 40 s")).toBeDefined();
    expect(screen.getByText("ler gastos e verbas, registrar gasto")).toBeDefined();
    expect(screen.getByText("editar perfil, apagar lançamentos")).toBeDefined();
    expect(screen.getByText(/Não reconhece este pedido/)).toBeDefined();
    expect(screen.getByRole("button", { name: "Autorizar" })).toBeDefined();
    expect(screen.getByRole("button", { name: "Recusar" })).toBeDefined();
    expect(client.approveAgent).not.toHaveBeenCalled();
  });

  it("aceita o código digitado e só aprova depois da confirmação na mesma tela", async () => {
    const client = fakeClient();
    renderPage(client);

    fireEvent.change(await screen.findByLabelText("Código de pareamento"), { target: { value: "abcd2345" } });
    fireEvent.click(screen.getByRole("button", { name: "Continuar" }));
    await screen.findByText("Cursor em notebook");
    expect(client.approveAgent).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: "Autorizar" }));

    await screen.findByText(/Agente autorizado/);
    expect(client.agentPairing).toHaveBeenCalledWith("ABCD-2345");
    expect(client.approveAgent).toHaveBeenCalledWith("ABCD-2345");
  });

  it("recusar invalida o pedido e informa", async () => {
    const client = fakeClient();
    renderPage(client, "ABCD-2345");
    await screen.findByText("Cursor em notebook");

    fireEvent.click(screen.getByRole("button", { name: "Recusar" }));

    await screen.findByText(/Pedido recusado/);
    expect(client.denyAgent).toHaveBeenCalledWith("ABCD-2345");
  });

  it("mostra a mesma mensagem genérica para código inválido, expirado ou usado", async () => {
    const client = fakeClient({ agentPairing: vi.fn().mockResolvedValue(null) });
    renderPage(client, "ZZZZ-ZZZZ");

    const message = await screen.findByText(
      "Código inválido, expirado ou já usado. Confira o código no terminal do agente.",
    );

    expect(message).toBeDefined();
    expect(screen.getByLabelText("Código de pareamento")).toBeDefined();
  });

  it("trata falha na aprovação como código indisponível", async () => {
    const client = fakeClient({ approveAgent: vi.fn().mockRejectedValue(new AuthError("invalid-code")) });
    renderPage(client, "ABCD-2345");
    await screen.findByText("Cursor em notebook");

    fireEvent.click(screen.getByRole("button", { name: "Autorizar" }));

    expect(await screen.findByText(/Código inválido, expirado ou já usado/)).toBeDefined();
  });
});

describe("AgentsPage - guia de conexão", () => {
  it("fica expandido só para quem não tem agentes e não veio com código", async () => {
    renderPage(fakeClient());

    await waitFor(() => expect(screen.getByText("Como conectar um agente novo").closest("details")?.open).toBe(true));
  });

  it("fica recolhido quando há agentes conectados", async () => {
    renderPage(fakeClient({ agentSessions: vi.fn().mockResolvedValue([session("s1", "Cursor")]) }));

    await screen.findByText("Agentes conectados (1)");

    expect(screen.getByText("Como conectar um agente novo").closest("details")?.open).toBe(false);
  });

  it("fica recolhido quando a página abre com um código", async () => {
    renderPage(fakeClient(), "ABCD-2345");
    await screen.findByText("Cursor em notebook");

    expect(screen.getByText("Como conectar um agente novo").closest("details")?.open).toBe(false);
  });

  it("traz a URL da API no snippet, troca por host e copia", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, "clipboard", { value: { writeText }, configurable: true });
    renderPage(fakeClient());
    const guide = (await screen.findByText("Como conectar um agente novo")).closest("details") as HTMLDetailsElement;
    await waitFor(() => expect(guide.open).toBe(true));

    expect(within(guide).getByText(/"CONTROLE_GASTOS_API_BASE_URL": "https:\/\/gastos.example.com"/)).toBeDefined();
    fireEvent.click(within(guide).getByRole("button", { name: "Copiar" }));
    await within(guide).findByRole("button", { name: "Copiado" });
    expect(writeText).toHaveBeenCalledWith(expect.stringContaining("https://gastos.example.com"));

    fireEvent.click(within(guide).getByRole("button", { name: "Claude Code" }));
    expect(within(guide).getByText(/claude mcp add controle-gastos -e CONTROLE_GASTOS_API_BASE_URL=https:\/\/gastos.example.com/))
      .toBeDefined();
  });

  it("nunca mostra senha, token nem segredo de dispositivo", async () => {
    renderPage(fakeClient());
    await screen.findByText("Como conectar um agente novo");

    expect(document.body.textContent).not.toMatch(/deviceSecret|accessToken|refreshToken/);
  });
});

describe("AgentsPage - agentes conectados", () => {
  it("lista os agentes e revoga depois da confirmação", async () => {
    const client = fakeClient({
      agentSessions: vi.fn().mockResolvedValue([session("s1", "Cursor em notebook"), session("s2", "Windsurf")]),
    });
    renderPage(client);
    await screen.findByText("Agentes conectados (2)");

    fireEvent.click(screen.getByRole("button", { name: "Revogar Cursor em notebook" }));
    expect(client.revokeAgent).not.toHaveBeenCalled();
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Revogar" }));

    await waitFor(() => expect(client.revokeAgent).toHaveBeenCalledWith("s1"));
    await screen.findByText("Agentes conectados (1)");
    expect(screen.queryByText("Cursor em notebook")).toBeNull();
    expect(screen.getByText("Windsurf")).toBeDefined();
  });

  it("mostra o estado vazio com orientação", async () => {
    renderPage(fakeClient());

    expect(await screen.findByText(/Nenhum agente conectado/)).toBeDefined();
    expect(screen.getByText("Agentes conectados (0)")).toBeDefined();
  });
});

describe("AgentsPage - ideias de uso", () => {
  it("mostra os cards, copia o pedido e marca a B3 como em breve sem botão", async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, "clipboard", { value: { writeText }, configurable: true });
    renderPage(fakeClient());

    const ideas = (await screen.findByRole("heading", { name: "O que pedir ao agente" })).closest("section")!;
    expect(within(ideas).getByText("Importar o extrato da B3 (em breve)")).toBeDefined();
    expect(within(ideas).getAllByRole("button", { name: "Copiar pedido" })).toHaveLength(3);

    fireEvent.click(within(ideas).getAllByRole("button", { name: "Copiar pedido" })[0]);
    await waitFor(() => expect(writeText).toHaveBeenCalledWith(expect.stringContaining("Registre 45,90")));
  });
});
