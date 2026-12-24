import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import SecuritySettingsRoute from "./page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
  useSearchParams: () => new URLSearchParams(),
  usePathname: () => "/conta/seguranca",
}));

const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status });

function stubApi({ emailVerified = false, resend = 202 } = {}) {
  const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input);
    if (url.endsWith("/auth/refresh")) return json({ accessToken: "a", tokenType: "Bearer", expiresIn: 900 });
    if (url.endsWith("/users/me")) {
      return json({ id: "u1", email: "ana@example.com", emailVerified, createdAt: "", updatedAt: "" });
    }
    if (url.endsWith("/mfa/status")) return json({ status: "DISABLED", pendingExpiresAt: null });
    if (url.endsWith("/auth/login-methods")) return json({ hasPassword: true, linkedProviders: [] });
    if (url.endsWith("/auth/email-verification")) return new Response(null, { status: resend });
    return json({}, 404);
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

const warning = /e-mail.*(não|ainda não).*(confirmado|verificado)/i;

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("tela de segurança - verificação de e-mail", () => {
  it("mostra o aviso e o botão de reenvio para conta não verificada", async () => {
    stubApi();

    render(<SecuritySettingsRoute />);

    expect(await screen.findByText(warning)).toBeDefined();
    expect(screen.getByRole("button", { name: /reenviar/i })).toBeDefined();
  });

  it("não mostra o aviso para conta verificada", async () => {
    stubApi({ emailVerified: true });

    render(<SecuritySettingsRoute />);
    await screen.findByRole("heading", { name: "Contas conectadas" });

    expect(screen.queryByText(warning)).toBeNull();
    expect(screen.queryByRole("button", { name: /reenviar/i })).toBeNull();
  });

  it("pede um novo link à API ao reenviar", async () => {
    const api = stubApi();
    render(<SecuritySettingsRoute />);

    fireEvent.click(await screen.findByRole("button", { name: /reenviar/i }));

    await waitFor(() =>
      expect(api.mock.calls.some(([url]) => String(url).endsWith("/auth/email-verification"))).toBe(true));
    expect(await screen.findByText(/enviamos|link enviado/i)).toBeDefined();
  });

  it("avisa quando o reenvio falha", async () => {
    stubApi({ resend: 500 });
    render(<SecuritySettingsRoute />);

    fireEvent.click(await screen.findByRole("button", { name: /reenviar/i }));

    expect(await screen.findByText(/não foi possível (reenviar|enviar)/i)).toBeDefined();
  });
});
