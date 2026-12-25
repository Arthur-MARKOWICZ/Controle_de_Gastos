import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import VerifyEmailPage from "./page";

vi.mock("next/navigation", () => ({
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
  useSearchParams: () => new URLSearchParams(),
  usePathname: () => "/verificar-email",
}));

const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status });
const user = { id: "u1", email: "ana@example.com", emailVerified: false, createdAt: "", updatedAt: "" };
const tokens = { accessToken: "a", tokenType: "Bearer", expiresIn: 900 };

function stubApi({ session = true, confirm = 204, resend = 202 } = {}) {
  const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input);
    if (url.endsWith("/auth/refresh")) return session ? json(tokens) : json({}, 401);
    // Entrar cria o cookie de sessão: os refresh seguintes (aviso entre abas) passam a valer.
    if (url.endsWith("/auth/login")) {
      session = true;
      return json(tokens);
    }
    if (url.endsWith("/users/me")) return json(user);
    if (url.endsWith("/auth/email-verification/confirm")) {
      return confirm === 204
        ? new Response(null, { status: 204 })
        : json({ code: "EMAIL_VERIFICATION_INVALID" }, confirm);
    }
    if (url.endsWith("/auth/email-verification")) return new Response(null, { status: resend });
    return json({}, 404);
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

const calls = (fetchMock: ReturnType<typeof stubApi>, suffix: string) =>
  (fetchMock.mock.calls as unknown as [RequestInfo, RequestInit?][]).filter(([url]) => String(url).endsWith(suffix));

const sentTokens = (fetchMock: ReturnType<typeof stubApi>) =>
  calls(fetchMock, "/email-verification/confirm").map(([, init]) => JSON.parse(String(init?.body)).token);

function openLink(token: string) {
  window.history.replaceState({}, "", `/verificar-email#token=${token}`);
}

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  sessionStorage.clear();
  window.history.replaceState({}, "", "/");
});

describe("página de confirmação de e-mail", () => {
  it("confirma o token do link quando há sessão e mostra o resultado", async () => {
    const api = stubApi();
    openLink("abc");

    render(<VerifyEmailPage />);

    expect(await screen.findByText(/e-mail confirmado/i)).toBeDefined();
    expect(sentTokens(api)).toEqual(["abc"]);
  });

  it("pede login antes e conclui a confirmação depois de entrar", async () => {
    const api = stubApi({ session: false });
    openLink("abc");
    render(<VerifyEmailPage />);

    fireEvent.change(await screen.findByLabelText("E-mail"), { target: { value: "ana@example.com" } });
    expect(sentTokens(api)).toEqual([]);
    fireEvent.change(screen.getByLabelText("Senha"), { target: { value: "frase segura de teste" } });
    fireEvent.click(screen.getByRole("button", { name: "Entrar com segurança" }));

    expect(await screen.findByText(/e-mail confirmado/i)).toBeDefined();
    expect(sentTokens(api)).toEqual(["abc"]);
  });

  it("não perde o link quando o login recarrega a página", async () => {
    stubApi({ session: false });
    openLink("abc");
    render(<VerifyEmailPage />);
    await screen.findByLabelText("E-mail");
    cleanup();
    window.history.replaceState({}, "", "/verificar-email");
    const api = stubApi();

    render(<VerifyEmailPage />);

    await waitFor(() => expect(sentTokens(api)).toEqual(["abc"]));
  });

  it("explica que o link foi recusado e oferece o reenvio", async () => {
    const api = stubApi({ confirm: 400 });
    openLink("velho");
    render(<VerifyEmailPage />);

    fireEvent.click(await screen.findByRole("button", { name: /reenviar/i }));

    await waitFor(() => expect(calls(api, "/auth/email-verification")).toHaveLength(1));
    expect(screen.getByText(/link.*(inválido|expirou)/i)).toBeDefined();
    expect(screen.queryByText(/e-mail confirmado/i)).toBeNull();
  });

  it("avisa quando o reenvio falha", async () => {
    stubApi({ confirm: 400, resend: 500 });
    openLink("velho");
    render(<VerifyEmailPage />);

    fireEvent.click(await screen.findByRole("button", { name: /reenviar/i }));

    expect(await screen.findByText(/não foi possível (reenviar|enviar)/i)).toBeDefined();
  });

  it("sem token não chama a confirmação e oferece o reenvio", async () => {
    const api = stubApi();
    window.history.replaceState({}, "", "/verificar-email");

    render(<VerifyEmailPage />);

    expect(await screen.findByRole("button", { name: /reenviar/i })).toBeDefined();
    expect(sentTokens(api)).toEqual([]);
  });

  it("não declara confirmado quando a API falha", async () => {
    stubApi({ confirm: 500 });
    openLink("abc");

    render(<VerifyEmailPage />);

    expect(await screen.findByRole("alert")).toBeDefined();
    expect(screen.queryByText(/e-mail confirmado/i)).toBeNull();
  });
});
