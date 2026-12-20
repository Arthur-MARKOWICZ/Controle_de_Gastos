import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { AuthClient, LoginMethods, MfaStatus } from "../../auth/auth-client";
import { SecuritySettings } from "./SecuritySettings";

afterEach(cleanup);

function fakeClient(
  loginMethods: LoginMethods,
  overrides: Partial<AuthClient> = {},
): AuthClient {
  return {
    mfaStatus: vi.fn().mockResolvedValue({ status: "DISABLED", pendingExpiresAt: null } satisfies MfaStatus),
    loginMethods: vi.fn().mockResolvedValue(loginMethods),
    connectOAuth: vi.fn().mockResolvedValue(undefined),
    unlinkProvider: vi.fn().mockResolvedValue(undefined),
    addPassword: vi.fn().mockResolvedValue(undefined),
    disableMfa: vi.fn().mockResolvedValue(undefined),
    regenerateRecoveryCodes: vi.fn().mockResolvedValue(["AAAA-BBBB"]),
    ...overrides,
  } as unknown as AuthClient;
}

describe("SecuritySettings - cabeçalho da página", () => {
  it("tem um único h1 e usa h2 nas seções internas", async () => {
    const client = fakeClient({ hasPassword: true, linkedProviders: [] });
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    await screen.findByRole("button", { name: "Conectar Google" });

    const h1 = screen.getAllByRole("heading", { level: 1 });
    expect(h1).toHaveLength(1);
    expect(h1[0].textContent).toBe("Segurança");
    expect(screen.getByRole("heading", { level: 2, name: "Contas conectadas" })).toBeDefined();
  });
});

describe("SecuritySettings - agentes de IA", () => {
  it("leva para a página de agentes", async () => {
    const client = fakeClient({ hasPassword: true, linkedProviders: [] });
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    const link = await screen.findByRole("link", { name: "Gerenciar agentes →" });

    expect(link.getAttribute("href")).toBe("/conta/agentes");
  });
});

describe("SecuritySettings - contas conectadas", () => {
  it("mostra os dois provedores e permite conectar um que ainda não está vinculado", async () => {
    const client = fakeClient({ hasPassword: true, linkedProviders: [] });
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    const connectButton = await screen.findByRole("button", { name: "Conectar Google" });
    fireEvent.click(connectButton);

    expect(client.connectOAuth).toHaveBeenCalledWith("google");
  });

  it("desabilita desconectar quando é o único método de login restante", async () => {
    const client = fakeClient({ hasPassword: false, linkedProviders: ["google"] });
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    const disconnectButton = await screen.findByRole("button", { name: "Desconectar Google" });

    expect(disconnectButton).toHaveProperty("disabled", true);
  });

  it("permite desconectar quando ainda sobra outro método de login", async () => {
    const client = fakeClient({ hasPassword: false, linkedProviders: ["google", "github"] });
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    const disconnectButton = await screen.findByRole("button", { name: "Desconectar Google" });
    expect(disconnectButton).toHaveProperty("disabled", false);
    fireEvent.click(disconnectButton);

    expect(client.unlinkProvider).toHaveBeenCalledWith("google");
    expect(await screen.findByRole("button", { name: "Conectar Google" })).toBeDefined();
  });

  it("oferece cadastrar senha só quando a conta ainda não tem uma, e salva com sucesso", async () => {
    const client = fakeClient({ hasPassword: false, linkedProviders: ["google"] });
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    fireEvent.click(await screen.findByRole("button", { name: "Cadastrar senha" }));
    fireEvent.change(screen.getByLabelText("Nova senha"), { target: { value: "uma frase bem segura" } });
    fireEvent.submit(screen.getByRole("button", { name: "Salvar senha" }).closest("form")!);

    expect(client.addPassword).toHaveBeenCalledWith("uma frase bem segura");
    const disconnectButton = await screen.findByRole("button", { name: "Desconectar Google" });
    expect(disconnectButton).toHaveProperty("disabled", false);
  });

  it("mostra o aviso de conexão vindo do retorno do provedor", async () => {
    const client = fakeClient({ hasPassword: true, linkedProviders: ["google"] });
    render(<SecuritySettings client={client} email="ana@example.com" connectionNotice="Conta Google conectada com sucesso." onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    expect(await screen.findByText("Conta Google conectada com sucesso.")).toBeDefined();
  });
});

describe("SecuritySettings - MFA", () => {
  it("não trata falha de consulta como Desativada e oferece retry", async () => {
    const client = fakeClient(
      { hasPassword: true, linkedProviders: [] },
      { mfaStatus: vi.fn().mockRejectedValue(new Error("rede")) },
    );
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    expect(await screen.findByRole("alert")).toBeDefined();
    expect(screen.queryByText(/desativada/i)).toBeNull();
    expect(screen.getByRole("button", { name: "Tentar novamente" })).toBeDefined();
  });

  it("ao desativar MFA notifica mfa-disabled", async () => {
    const onLoggedOut = vi.fn();
    const client = fakeClient(
      { hasPassword: true, linkedProviders: [] },
      { mfaStatus: vi.fn().mockResolvedValue({ status: "ENABLED", pendingExpiresAt: null } satisfies MfaStatus) },
    );
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={onLoggedOut} onLogout={vi.fn()} />);

    fireEvent.click(await screen.findByRole("button", { name: "Desativar MFA" }));
    fireEvent.change(screen.getByLabelText("Senha atual"), { target: { value: "senha-correta-12" } });
    fireEvent.submit(screen.getByRole("button", { name: "Confirmar desativação" }).closest("form")!);

    await waitFor(() => expect(onLoggedOut).toHaveBeenCalledWith("mfa-disabled"));
    expect(client.disableMfa).toHaveBeenCalledWith("senha-correta-12");
  });
});

describe("SecuritySettings - erros e o que não pode acontecer", () => {
  const enabled = { mfaStatus: vi.fn().mockResolvedValue({ status: "ENABLED", pendingExpiresAt: null } satisfies MfaStatus) };

  it("senha errada ao desativar MFA mostra a mensagem e não encerra a sessão", async () => {
    const onLoggedOut = vi.fn();
    const client = fakeClient(
      { hasPassword: true, linkedProviders: [] },
      { ...enabled, disableMfa: vi.fn().mockRejectedValue(new Error("401")) },
    );
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={onLoggedOut} onLogout={vi.fn()} />);

    fireEvent.click(await screen.findByRole("button", { name: "Desativar MFA" }));
    fireEvent.change(screen.getByLabelText("Senha atual"), { target: { value: "senha-errada-123" } });
    fireEvent.submit(screen.getByRole("button", { name: "Confirmar desativação" }).closest("form")!);

    expect(await screen.findByText("Senha incorreta ou operação indisponível. Tente novamente.")).toBeDefined();
    expect(onLoggedOut).not.toHaveBeenCalled();
    expect((screen.getByLabelText("Senha atual") as HTMLInputElement).value).toBe("");
  });

  it("senha errada ao gerar novos códigos não mostra código nenhum", async () => {
    const client = fakeClient(
      { hasPassword: true, linkedProviders: [] },
      { ...enabled, regenerateRecoveryCodes: vi.fn().mockRejectedValue(new Error("401")) },
    );
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    fireEvent.click(await screen.findByRole("button", { name: "Gerar novos recovery codes" }));
    fireEvent.change(screen.getByLabelText("Senha atual"), { target: { value: "senha-errada-123" } });
    fireEvent.submit(screen.getByRole("button", { name: "Gerar novos códigos" }).closest("form")!);

    expect(await screen.findByText("Senha incorreta ou operação indisponível. Tente novamente.")).toBeDefined();
    expect(screen.queryByText("AAAA-BBBB")).toBeNull();
  });

  it("falha ao desconectar mostra a mensagem da API e mantém o provedor conectado", async () => {
    const client = fakeClient(
      { hasPassword: true, linkedProviders: ["google"] },
      { unlinkProvider: vi.fn().mockRejectedValue(new Error("Não é possível remover o último método de login.")) },
    );
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    fireEvent.click(await screen.findByRole("button", { name: "Desconectar Google" }));

    expect(await screen.findByText("Não é possível remover o último método de login.")).toBeDefined();
    expect(screen.getByRole("button", { name: "Desconectar Google" })).toBeDefined();
    expect(screen.queryByRole("button", { name: "Conectar Google" })).toBeNull();
  });

  it("falha ao iniciar a conexão mostra a mensagem genérica", async () => {
    const client = fakeClient(
      { hasPassword: true, linkedProviders: [] },
      { connectOAuth: vi.fn().mockRejectedValue(new Error("rede")) },
    );
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    fireEvent.click(await screen.findByRole("button", { name: "Conectar Google" }));

    expect(await screen.findByText("Não foi possível iniciar a conexão. Tente novamente.")).toBeDefined();
  });

  it("senha recusada no cadastro mantém a conta sem senha e o desconectar bloqueado", async () => {
    const client = fakeClient(
      { hasPassword: false, linkedProviders: ["google"] },
      { addPassword: vi.fn().mockRejectedValue(new Error("A senha deve ter entre 12 e 128 caracteres")) },
    );
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    fireEvent.click(await screen.findByRole("button", { name: "Cadastrar senha" }));
    fireEvent.change(screen.getByLabelText("Nova senha"), { target: { value: "curta" } });
    fireEvent.submit(screen.getByRole("button", { name: "Salvar senha" }).closest("form")!);

    expect(await screen.findByText("A senha deve ter entre 12 e 128 caracteres")).toBeDefined();
    expect(screen.getByRole("button", { name: "Desconectar Google" })).toHaveProperty("disabled", true);
  });

  it("falha ao consultar o status do MFA mostra a mensagem exata", async () => {
    const client = fakeClient(
      { hasPassword: true, linkedProviders: [] },
      { mfaStatus: vi.fn().mockRejectedValue(new Error("rede")) },
    );
    render(<SecuritySettings client={client} email="ana@example.com" onLoggedOut={vi.fn()} onLogout={vi.fn()} />);

    expect((await screen.findByRole("alert")).textContent)
      .toContain("Não foi possível consultar o status da autenticação em duas etapas.");
  });
});
