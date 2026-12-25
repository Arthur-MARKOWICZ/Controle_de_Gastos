import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { ThemeProvider } from "../../theme/ThemeProvider";
import { AppShell } from "./AppShell";

beforeAll(() => {
  HTMLDialogElement.prototype.showModal = vi.fn(function (this: HTMLDialogElement) {
    this.open = true;
  });
  HTMLDialogElement.prototype.close = vi.fn(function (this: HTMLDialogElement) {
    this.open = false;
  });
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

describe("AppShell", () => {
  it("reúne navegação, seletor de área, botão de gasto rápido, conta e aparência", () => {
    const onQuickExpense = vi.fn();
    render(
      <ThemeProvider>
        <AppShell
          current="envelopes"
          email="pessoa@example.com"
          month="2026-08"
          onLogout={vi.fn()}
          onQuickExpense={onQuickExpense}
        >
          <h1>Verbas</h1>
        </AppShell>
      </ThemeProvider>,
    );

    expect(screen.getByRole("navigation", { name: "Navegação principal" })).toBeDefined();
    expect(screen.getByText("Dia a dia")).toBeDefined();
    expect(screen.getByRole("link", { name: "Verbas" }).getAttribute("aria-current")).toBe("page");
    expect(screen.getByRole("link", { name: "Verbas" }).getAttribute("href")).toBe("/verbas?month=2026-08");
    expect(screen.queryByRole("link", { name: "Orçamento" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Patrimônio" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Negócio" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Agentes de IA" })).toBeNull();
    expect(screen.getByLabelText("Tema")).toBeDefined();
    expect(screen.getByText("pessoa@example.com")).toBeDefined();
    expect(screen.getByRole("main").querySelector("h1")?.textContent).toBe("Verbas");

    fireEvent.click(screen.getByRole("button", { name: /Registrar gasto/i }));
    expect(onQuickExpense).toHaveBeenCalledTimes(1);
    expect(screen.getByLabelText("Verbas, visão geral").querySelector("svg")).toBeTruthy();
  });

  it("oferece Assinaturas no grupo Planejamento", () => {
    render(
      <ThemeProvider>
        <AppShell current="subscriptions" email="pessoa@example.com" onLogout={vi.fn()}>
          <h1>Assinaturas</h1>
        </AppShell>
      </ThemeProvider>,
    );

    const link = screen.getByRole("link", { name: "Assinaturas" });
    expect(link.getAttribute("href")).toBe("/assinaturas");
    expect(link.getAttribute("aria-current")).toBe("page");
    expect(link.closest("ul")!.parentElement!.textContent).toContain("Planejamento");
  });

  it("aciona o lançamento rápido pelo atalho de teclado N no contexto de Orçamento", () => {
    const onQuickExpense = vi.fn();
    render(
      <ThemeProvider>
        <AppShell current="overview" email="pessoa@example.com" onLogout={vi.fn()} onQuickExpense={onQuickExpense}>
          <h1>Visão geral</h1>
        </AppShell>
      </ThemeProvider>,
    );

    fireEvent.keyDown(window, { key: "n" });
    expect(onQuickExpense).toHaveBeenCalledTimes(1);
  });

  it("aciona o lançamento rápido com Ctrl+N e impede o atalho nativo", () => {
    const onQuickExpense = vi.fn();
    render(
      <ThemeProvider>
        <AppShell current="overview" email="pessoa@example.com" onLogout={vi.fn()} onQuickExpense={onQuickExpense}>
          <h1>Visão geral</h1>
        </AppShell>
      </ThemeProvider>,
    );

    const event = new KeyboardEvent("keydown", { key: "n", ctrlKey: true, cancelable: true });
    const prevented = !window.dispatchEvent(event) || event.defaultPrevented;
    expect(onQuickExpense).toHaveBeenCalledTimes(1);
    expect(prevented).toBe(true);
  });

  it("não dispara o atalho N quando o foco está em um campo de texto", () => {
    const onQuickExpense = vi.fn();
    render(
      <ThemeProvider>
        <AppShell current="overview" email="pessoa@example.com" onLogout={vi.fn()} onQuickExpense={onQuickExpense}>
          <input aria-label="Busca" />
        </AppShell>
      </ThemeProvider>,
    );

    const input = screen.getByLabelText("Busca");
    input.focus();
    fireEvent.keyDown(input, { key: "n" });
    fireEvent.keyDown(input, { key: "n", ctrlKey: true });
    expect(onQuickExpense).not.toHaveBeenCalled();
  });

  it("distingue Histórico de Gastos anuais e marca a página atual", () => {
    render(
      <ThemeProvider>
        <AppShell current="expenses" email="pessoa@example.com" onLogout={vi.fn()}>
          <h1>Histórico</h1>
        </AppShell>
      </ThemeProvider>,
    );

    const historico = screen.getByRole("link", { name: /Histórico/ });
    const anuais = screen.getByRole("link", { name: /Gastos anuais/ });

    expect(historico.getAttribute("href")).toBe("/gastos");
    expect(anuais.getAttribute("href")).toBe("/gastos-anuais");
    expect(historico).not.toBe(anuais);
    expect(historico.getAttribute("aria-current")).toBe("page");
    expect(anuais.getAttribute("aria-current")).toBeNull();
  });

  it("alterna para a área Patrimônio em /carteira exibindo Carteira antes de Configurações", () => {
    render(
      <ThemeProvider>
        <AppShell current="carteira" email="pessoa@example.com" onLogout={vi.fn()}>
          <h1>Carteira</h1>
        </AppShell>
      </ThemeProvider>,
    );

    expect(screen.getByRole("link", { name: "Patrimônio" }).getAttribute("aria-current")).toBe("true");
    const carteira = screen.getByRole("link", { name: "Carteira" });
    expect(carteira.getAttribute("href")).toBe("/carteira");
    expect(carteira.getAttribute("aria-current")).toBe("page");
    expect(screen.queryByRole("link", { name: "Verbas" })).toBeNull();

    const navLinks = screen.getByRole("navigation", { name: "Navegação principal" }).querySelectorAll("a");
    const hrefs = Array.from(navLinks).map((link) => link.getAttribute("href"));
    expect(hrefs.indexOf("/carteira")).toBeLessThan(hrefs.indexOf("/configuracoes"));
  });

  it("oculta Agentes de IA no menu padrão mesmo na rota direta", () => {
    render(
      <ThemeProvider>
        <AppShell current="agents" email="pessoa@example.com" onLogout={vi.fn()}>
          <h1>Agentes</h1>
        </AppShell>
      </ThemeProvider>,
    );

    expect(screen.queryByRole("link", { name: "Agentes de IA" })).toBeNull();
    expect(screen.getByRole("button", { name: "Mais destinos (página atual neste menu)", hidden: true })).toBeDefined();
  });

  it("mostra a navegação mobile no primeiro render quando a viewport é estreita", () => {
    vi.stubGlobal("matchMedia", (query: string) => ({
      matches: query === "(max-width: 64rem)",
      addEventListener() {},
      removeEventListener() {},
    }));
    render(
      <ThemeProvider>
        <AppShell current="overview" email="pessoa@example.com" onLogout={vi.fn()}>
          <h1>Visão geral</h1>
        </AppShell>
      </ThemeProvider>,
    );

    const nav = screen.getByRole("navigation", { name: "Navegação principal" });
    expect(nav.hasAttribute("hidden")).toBe(false);
    expect(screen.getByRole("button", { name: "Mais destinos" })).toBeDefined();
    expect(screen.getByRole("link", { name: "Visão geral" })).toBeDefined();
    expect(screen.getByRole("navigation", { name: "Navegação principal", hidden: true }).parentElement
      ?.querySelector("nav[hidden]")).toBeTruthy();
  });

  it("mostra o agrupador Mais com Planejamento e Conta", () => {
    render(
      <ThemeProvider>
        <AppShell current="overview" email="pessoa@example.com" onLogout={vi.fn()}>
          <h1>Visão geral</h1>
        </AppShell>
      </ThemeProvider>,
    );

    const more = screen.getByRole("button", { name: "Mais destinos", hidden: true });
    expect(more.getAttribute("aria-haspopup")).toBe("dialog");
    expect(more.getAttribute("aria-controls")).toBe("mobile-more-nav");
    fireEvent.click(more);
    const dialog = screen.getByRole("dialog", { name: "Mais" });
    expect(within(dialog).getByRole("heading", { name: "Planejamento" })).toBeDefined();
    expect(within(dialog).getByRole("heading", { name: "Conta" })).toBeDefined();
    fireEvent.click(within(dialog).getByRole("link", { name: "Gastos anuais" }));
  });

  it("publica a altura da barra superior em --app-sticky-top só em tela estreita", () => {
    let narrowMatches = true;
    const observe = vi.fn();
    vi.stubGlobal("ResizeObserver", class { observe = observe; disconnect() {} });
    vi.stubGlobal("matchMedia", () => ({ get matches() { return narrowMatches; }, addEventListener() {}, removeEventListener() {} }));
    const height = vi.spyOn(HTMLElement.prototype, "offsetHeight", "get").mockReturnValue(121);
    const { container, unmount } = render(
      <ThemeProvider>
        <AppShell current="expenses" email="pessoa@example.com" onLogout={vi.fn()}>
          <h1>Histórico</h1>
        </AppShell>
      </ThemeProvider>,
    );

    expect((container.firstElementChild as HTMLElement).style.getPropertyValue("--app-sticky-top")).toBe("121px");
    unmount();
    narrowMatches = false;
    const desktop = render(
      <ThemeProvider>
        <AppShell current="expenses" email="pessoa@example.com" onLogout={vi.fn()}>
          <h1>Histórico</h1>
        </AppShell>
      </ThemeProvider>,
    );
    expect((desktop.container.firstElementChild as HTMLElement).style.getPropertyValue("--app-sticky-top")).toBe("0px");
    height.mockRestore();
    vi.unstubAllGlobals();
  });

  it("atualiza --app-sticky-top quando a altura da barra muda", () => {
    let notify: () => void = () => undefined;
    vi.stubGlobal("ResizeObserver", class { constructor(cb: () => void) { notify = cb; } observe() {} disconnect() {} });
    vi.stubGlobal("matchMedia", () => ({ matches: true, addEventListener() {}, removeEventListener() {} }));
    const height = vi.spyOn(HTMLElement.prototype, "offsetHeight", "get").mockReturnValue(152);
    const { container } = render(
      <ThemeProvider>
        <AppShell current="expenses" email="pessoa@example.com" onLogout={vi.fn()}>
          <h1>Histórico</h1>
        </AppShell>
      </ThemeProvider>,
    );
    const shell = container.firstElementChild as HTMLElement;
    expect(shell.style.getPropertyValue("--app-sticky-top")).toBe("152px");

    height.mockReturnValue(121);
    notify();

    expect(shell.style.getPropertyValue("--app-sticky-top")).toBe("121px");
    height.mockRestore();
    vi.unstubAllGlobals();
  });
});
