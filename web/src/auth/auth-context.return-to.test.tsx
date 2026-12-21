import { act, cleanup, render } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AuthProvider, useAuth } from "./auth-context";

afterEach(() => {
  cleanup();
  sessionStorage.clear();
  vi.unstubAllGlobals();
});

function StartOAuth() {
  const auth = useAuth();
  return <button onClick={() => auth.startOAuthLogin("google")}>entrar</button>;
}

describe("AuthProvider - retorno após login social", () => {
  it("guarda /conta/agentes com o código antes de sair para o provedor", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response("{}", { status: 500 })));
    window.history.replaceState(null, "", "/conta/agentes?codigo=ABCD-2345");
    const { getByText } = render(<AuthProvider skipInitialRestore><StartOAuth /></AuthProvider>);

    await act(async () => getByText("entrar").click());

    expect(sessionStorage.getItem("controle-gastos-return-to")).toBe("/conta/agentes?codigo=ABCD-2345");
  });

  it("não guarda outras rotas", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response("{}", { status: 500 })));
    window.history.replaceState(null, "", "/verbas");
    const { getByText } = render(<AuthProvider skipInitialRestore><StartOAuth /></AuthProvider>);

    await act(async () => getByText("entrar").click());

    expect(sessionStorage.getItem("controle-gastos-return-to")).toBeNull();
  });
});
