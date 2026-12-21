import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import AgentsRoute from "./page";

const mockUseAuth = vi.fn();
const startOAuthLogin = vi.fn();

vi.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("codigo=ABCD-2345"),
}));

vi.mock("../../../auth/auth-context", () => ({
  AuthProvider: ({ children }: { children: React.ReactNode }) => children,
  useAuth: () => mockUseAuth(),
}));

const client = {
  apiBaseUrl: "https://gastos.example.com",
  agentPairing: vi.fn().mockResolvedValue({
    label: "Cursor em notebook",
    requestedAt: new Date().toISOString(),
    expiresAt: new Date(Date.now() + 600_000).toISOString(),
  }),
  agentSessions: vi.fn().mockResolvedValue([]),
};

function auth(state: string) {
  return {
    state, error: null, client, mfaRestrictedToken: null,
    user: state === "authenticated" ? { id: "u1", email: "ana@example.com" } : null,
    login: vi.fn(), register: vi.fn(), logout: vi.fn(), verifyMfa: vi.fn(), verifyRecoveryCode: vi.fn(),
    finishMfaRecoverySetup: vi.fn(), startOAuthLogin,
  };
}

beforeEach(() => window.history.replaceState(null, "", "/conta/agentes?codigo=ABCD-2345"));
afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe("rota /conta/agentes", () => {
  it("sem sessão pede o login na própria rota, sem consultar o código, e mantém a URL com o código", () => {
    mockUseAuth.mockReturnValue(auth("anonymous"));

    render(<AgentsRoute />);

    expect(screen.getByRole("button", { name: /google/i })).toBeDefined();
    expect(client.agentPairing).not.toHaveBeenCalled();
    expect(window.location.pathname + window.location.search).toBe("/conta/agentes?codigo=ABCD-2345");
  });

  it("após o login a mesma URL abre direto a tela de autorização do código", async () => {
    mockUseAuth.mockReturnValue(auth("authenticated"));

    await act(async () => {
      render(<AgentsRoute />);
    });

    expect(await screen.findByText("Cursor em notebook")).toBeDefined();
    expect(client.agentPairing).toHaveBeenCalledWith("ABCD-2345");
    expect(screen.getByRole("button", { name: "Autorizar" })).toBeDefined();
  });

  it("o login social parte com a rota de agentes e o código lembrados", () => {
    mockUseAuth.mockReturnValue(auth("anonymous"));
    render(<AgentsRoute />);

    fireEvent.click(screen.getByRole("button", { name: /google/i }));

    expect(startOAuthLogin).toHaveBeenCalledWith("google");
  });
});
