import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { HiddenModuleNotice } from "./HiddenModuleNotice";

const state = vi.hoisted(() => ({
  modules: { carteira: false, business: false, agents: false },
  loading: false,
  error: null as string | null,
  save: vi.fn(),
}));

vi.mock("../../hooks/optional-modules", () => ({
  useOptionalModules: () => state,
}));

afterEach(() => {
  cleanup();
  state.modules = { carteira: false, business: false, agents: false };
  state.loading = false;
  state.error = null;
  state.save.mockReset();
});

describe("HiddenModuleNotice", () => {
  it("não aparece enquanto carrega", () => {
    state.loading = true;
    const { container } = render(<HiddenModuleNotice module="carteira" />);
    expect(container.textContent).toBe("");
  });

  it("não aparece quando o carregamento das preferências falhou", () => {
    state.error = "Não foi possível carregar os módulos.";
    const { container } = render(<HiddenModuleNotice module="carteira" />);
    expect(container.textContent).toBe("");
  });

  it("não aparece quando o módulo já está no menu", () => {
    state.modules = { carteira: true, business: false, agents: false };
    const { container } = render(<HiddenModuleNotice module="carteira" />);
    expect(container.textContent).toBe("");
  });

  it("na carteira oferece mostrar no menu e voltar ao orçamento", async () => {
    state.save.mockResolvedValue({ carteira: true, business: false, agents: false });
    render(<HiddenModuleNotice module="carteira" />);
    expect(screen.getByRole("link", { name: "Voltar para Orçamento" }).getAttribute("href")).toBe("/");
    fireEvent.click(screen.getByRole("button", { name: "Mostrar no menu" }));
    await waitFor(() => expect(state.save).toHaveBeenCalledWith({ carteira: true, business: false, agents: false }));
  });

  it("no negócio não oferece o atalho de orçamento", () => {
    render(<HiddenModuleNotice module="business" />);
    expect(screen.queryByRole("link", { name: "Voltar para Orçamento" })).toBeNull();
    expect(screen.getByRole("button", { name: "Mostrar no menu" })).toBeDefined();
  });

  it("nos agentes permanece oculto se o módulo está ativo", () => {
    state.modules = { carteira: false, business: false, agents: true };
    const { container } = render(<HiddenModuleNotice module="agents" />);
    expect(container.textContent).toBe("");
  });

  it("falha ao salvar não some com o aviso", async () => {
    state.save.mockRejectedValue(new Error("falhou"));
    render(<HiddenModuleNotice module="agents" />);
    fireEvent.click(screen.getByRole("button", { name: "Mostrar no menu" }));
    await waitFor(() => expect(state.save).toHaveBeenCalled());
    expect(screen.getByRole("button", { name: "Mostrar no menu" })).toBeDefined();
    expect((await screen.findByRole("alert")).textContent).toMatch(/Não foi possível atualizar o menu/);
  });

  it("usa o tom informativo", () => {
    render(<HiddenModuleNotice module="business" />);
    expect(screen.getByRole("status")).toBeDefined();
  });
});
