import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { OptionalModulesSection } from "./OptionalModulesSection";

const state = vi.hoisted(() => ({
  modules: { carteira: false, business: false, agents: false },
  loading: false,
  error: null as string | null,
  refresh: vi.fn(),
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
  state.refresh.mockReset();
  state.save.mockReset();
});

describe("OptionalModulesSection", () => {
  it("mostra carregamento", () => {
    state.loading = true;
    render(<OptionalModulesSection />);
    expect(screen.getByRole("status").textContent).toMatch(/Carregando módulos/);
  });

  it("erro ao carregar oferece tentar novamente", () => {
    state.error = "falhou";
    render(<OptionalModulesSection />);
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));
    expect(state.refresh).toHaveBeenCalled();
  });

  it("lista os três módulos desligados por padrão", () => {
    render(<OptionalModulesSection />);
    expect(screen.getByRole("checkbox", { name: /Carteira/ })).toHaveProperty("checked", false);
    expect(screen.getByRole("checkbox", { name: /Negócio/ })).toHaveProperty("checked", false);
    expect(screen.getByRole("checkbox", { name: /Agentes de IA/ })).toHaveProperty("checked", false);
    expect(screen.getByText(/Ocultar um módulo não apaga seus dados/)).toBeDefined();
  });

  it("salva de forma otimista e anuncia a confirmação", async () => {
    state.save.mockResolvedValue({ carteira: true, business: false, agents: false });
    render(<OptionalModulesSection />);
    fireEvent.click(screen.getByRole("checkbox", { name: /Carteira/ }));
    expect(screen.getByRole("group").getAttribute("aria-busy")).toBe("true");
    await waitFor(() => expect(state.save).toHaveBeenCalledWith({ carteira: true, business: false, agents: false }));
  });

  it("reverte e alerta quando a API falha", async () => {
    state.save.mockRejectedValue(new Error("falhou"));
    render(<OptionalModulesSection />);
    fireEvent.click(screen.getByRole("checkbox", { name: /Negócio/ }));
    expect(await screen.findByRole("alert")).toBeDefined();
    expect(screen.getByRole("checkbox", { name: /Negócio/ })).toHaveProperty("checked", false);
  });

  it("não perde o título acessível da seção", () => {
    render(<OptionalModulesSection />);
    expect(screen.getByRole("region", { name: "Módulos opcionais" })).toBeDefined();
  });

  it("checkboxes não enviam formulário", () => {
    render(<OptionalModulesSection />);
    screen.getAllByRole("checkbox").forEach((box) => expect(box.getAttribute("type")).toBe("checkbox"));
  });

  it("ignora clique concorrente enquanto o fieldset está ocupado e preserva o foco", async () => {
    let release: (value: { carteira: boolean; business: boolean; agents: boolean }) => void = () => undefined;
    state.save.mockImplementation(() => new Promise((resolve) => { release = resolve; }));
    render(<OptionalModulesSection />);
    const carteira = screen.getByRole("checkbox", { name: /Carteira/ });
    carteira.focus();
    fireEvent.click(carteira);
    expect(screen.getByRole("group").getAttribute("aria-busy")).toBe("true");
    fireEvent.click(screen.getByRole("checkbox", { name: /Negócio/ }));
    expect(state.save).toHaveBeenCalledTimes(1);
    expect(document.activeElement).toBe(carteira);
    release({ carteira: true, business: false, agents: false });
    await waitFor(() => expect(screen.getByRole("group").getAttribute("aria-busy")).toBeNull());
  });
});
