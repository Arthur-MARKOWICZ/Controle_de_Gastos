import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { TimelineItemDTO, TimelinePageDTO, TimelineTotalsDTO } from "../../lib/api";
import { addDays, todaySaoPaulo } from "../../lib/dates";
import { TimelineView } from "./TimelineView";

const getTimeline = vi.hoisted(() => ({ fn: vi.fn() }));
const authClient = vi.hoisted(() => ({}));
vi.mock("../../auth/auth-context", () => ({ useAuth: () => ({ client: authClient }) }));
vi.mock("../../lib/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/api")>()),
  createApiClient: () => ({ getTimeline: getTimeline.fn }),
}));

const money = (amount: string) => ({ amount, currency: "BRL" as const });
function item(id: string, type: TimelineItemDTO["type"], occurredAt: string, over: Partial<TimelineItemDTO> = {}): TimelineItemDTO {
  return { id, type, occurredAt, createdAt: `${occurredAt}T10:00:00Z`, description: id, ...over };
}
const page = (items: TimelineItemDTO[], nextCursor: string | null = null, totals?: TimelineTotalsDTO | null): TimelinePageDTO => ({
  items,
  nextCursor,
  totals,
});
const totalsOf = (income: string, expenses: string, balance: string): TimelineTotalsDTO => ({
  income: money(income),
  expenses: money(expenses),
  balance: money(balance),
});
const norm = (s: string | null) => (s ?? "").replace(/\s/g, " ");

const today = todaySaoPaulo();
const yesterday = addDays(today, -1);

beforeEach(() => {
  getTimeline.fn.mockReset();
});
afterEach(cleanup);

const clear = vi.fn();
function renderView(from = "2026-12-01", to = "2026-12-09", extra: Partial<React.ComponentProps<typeof TimelineView>> = {}) {
  return render(<TimelineView from={from} to={to} types={[]} q="" hasFilters={false} onClearFilters={clear} {...extra} />);
}

describe("TimelineView", () => {
  it("mostra carregando com role=status e consulta com from/to", () => {
    getTimeline.fn.mockReturnValue(new Promise(() => undefined));
    renderView();
    expect(screen.getByRole("status")).toBeTruthy();
    expect(getTimeline.fn).toHaveBeenCalledWith("2026-12-01", "2026-12-09", { types: [], q: "" });
  });

  it("agrupa por dia com Hoje/Ontem, total e itens na ordem", async () => {
    getTimeline.fn.mockResolvedValue(
      page([
        item("Mercado", "EXPENSE", today, { amount: money("86.40") }),
        item("Uber", "EXPENSE", today, { amount: money("34.50") }),
        item("Freela", "INCOME", today, { amount: money("200.00") }),
        item("Fechou", "MONTH_CLOSING", yesterday),
        item("Antigo", "EXPENSE", "2026-11-30", { amount: money("1.00") }),
      ]),
    );
    renderView();
    const headings = await screen.findAllByRole("heading", { level: 3 });
    expect(headings.map((h) => norm(h.textContent))).toEqual([
      expect.stringMatching(/^Hoje · /),
      expect.stringMatching(/^Ontem · /),
      expect.stringContaining("30/11/2026"),
    ]);
    const todayGroup = headings[0].closest("section")!;
    expect(norm(todayGroup.textContent)).toContain("+ R$ 79,10");
    expect(within(todayGroup).getAllByRole("listitem").map((li) => li.textContent)).toEqual([
      expect.stringContaining("Mercado"),
      expect.stringContaining("Uber"),
      expect.stringContaining("Freela"),
    ]);
    expect(norm(headings[1].closest("section")!.textContent)).toContain("—");
  });

  it("mostra rótulo, descrição, resumo e valores com sinal; fechamento sem R$", async () => {
    getTimeline.fn.mockResolvedValue(
      page([
        item("Mercado", "EXPENSE", today, { amount: money("86.40") }),
        item("13º salário", "INCOME", today, { amount: money("1200.00") }),
        item("Uber", "EXPENSE_EDITED", today, { amount: money("34.50"), summary: "R$ 30,00 → R$ 34,50" }),
        item("Fechou", "MONTH_CLOSING", yesterday),
      ]),
    );
    renderView();
    const mercado = (await screen.findByText("Mercado")).closest("li")!;
    expect(mercado.textContent).toContain("Gasto");
    expect(norm(mercado.textContent)).toContain("− R$ 86,40");
    const renda = screen.getByText("13º salário").closest("li")!;
    expect(renda.textContent).toContain("Renda extra");
    expect(norm(renda.textContent)).toContain("+ R$ 1.200,00");
    const editado = screen.getByText("Uber").closest("li")!;
    expect(editado.textContent).toContain("Gasto editado");
    expect(editado.textContent).toContain("R$ 30,00 → R$ 34,50");
    const fechamento = screen.getByText("Fechou").closest("li")!;
    expect(fechamento.textContent).toContain("Mês fechado");
    expect(fechamento.textContent).not.toContain("R$");
  });

  it.each([
    ["EXPENSE", "Gasto"],
    ["INCOME", "Renda extra"],
    ["RECURRING_CONFIRMED", "Recorrência confirmada"],
    ["EXPENSE_EDITED", "Gasto editado"],
    ["EXPENSE_DELETED", "Gasto excluído"],
    ["MONTH_CLOSING", "Mês fechado"],
  ] as const)("rótulo textual de %s", async (type, label) => {
    getTimeline.fn.mockResolvedValue(page([item("i", type, today)]));
    renderView();
    expect(await screen.findByText(label)).toBeTruthy();
  });

  it("carrega mais por cursor sem duplicar o dia e esconde o botão no fim", async () => {
    getTimeline.fn
      .mockResolvedValueOnce(page([item("a", "EXPENSE", today, { amount: money("1.00") })], "abc"))
      .mockResolvedValueOnce(page([item("b", "EXPENSE", today, { amount: money("2.00") })], null));
    renderView();
    fireEvent.click(await screen.findByRole("button", { name: "Carregar mais" }));
    await screen.findByText("b");
    expect(getTimeline.fn).toHaveBeenLastCalledWith("2026-12-01", "2026-12-09", { cursor: "abc", types: [], q: "" });
    expect(screen.getAllByRole("heading", { level: 3 })).toHaveLength(1);
    expect(screen.getByText("a")).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Carregar mais" })).toBeNull();
  });

  it("estado vazio", async () => {
    getTimeline.fn.mockResolvedValue(page([]));
    renderView();
    expect(await screen.findByText("Nenhum evento no período selecionado.")).toBeTruthy();
  });

  it("erro na primeira carga com Tentar novamente", async () => {
    getTimeline.fn.mockRejectedValueOnce(new Error("500")).mockResolvedValueOnce(page([item("a", "EXPENSE", today)]));
    renderView();
    fireEvent.click(await screen.findByRole("button", { name: "Tentar novamente" }));
    expect(await screen.findByText("a")).toBeTruthy();
    expect(getTimeline.fn).toHaveBeenCalledTimes(2);
  });

  it("erro ao carregar mais mantém os itens e permite nova tentativa", async () => {
    getTimeline.fn
      .mockResolvedValueOnce(page([item("a", "EXPENSE", today)], "abc"))
      .mockRejectedValueOnce(new Error("500"))
      .mockResolvedValueOnce(page([item("b", "EXPENSE", today)]));
    renderView();
    fireEvent.click(await screen.findByRole("button", { name: "Carregar mais" }));
    const retry = await screen.findByRole("button", { name: "Tentar novamente" });
    expect(screen.getByText("a")).toBeTruthy();
    fireEvent.click(retry);
    expect(await screen.findByText("b")).toBeTruthy();
    expect(getTimeline.fn).toHaveBeenLastCalledWith("2026-12-01", "2026-12-09", { cursor: "abc", types: [], q: "" });
  });

  it("descarta resposta atrasada ao trocar o período", async () => {
    let resolveOld: (p: TimelinePageDTO) => void = () => undefined;
    getTimeline.fn
      .mockReturnValueOnce(new Promise((r) => (resolveOld = r)))
      .mockResolvedValueOnce(page([item("novo", "EXPENSE", today)]));
    const { rerender } = renderView("2026-11-01", "2026-11-30");
    rerender(<TimelineView from="2026-12-01" to="2026-12-09" types={[]} q="" hasFilters={false} onClearFilters={clear} />);
    expect(await screen.findByText("novo")).toBeTruthy();
    await act(async () => resolveOld(page([item("velho", "EXPENSE", today)])));
    await waitFor(() => expect(screen.queryByText("velho")).toBeNull());
    expect(screen.getByText("novo")).toBeTruthy();
  });

  it("trocar types recomeça da primeira página filtrada e descarta resposta atrasada", async () => {
    getTimeline.fn
      .mockResolvedValueOnce(page([item("a1", "EXPENSE", today)], "c1"))
      .mockResolvedValueOnce(page([item("a2", "EXPENSE", today)], null));
    const { rerender } = renderView();
    await screen.findByText("a1");
    fireEvent.click(screen.getByRole("button", { name: "Carregar mais" }));
    await screen.findByText("a2");
    expect(getTimeline.fn).toHaveBeenLastCalledWith("2026-12-01", "2026-12-09", { cursor: "c1", types: [], q: "" });

    getTimeline.fn.mockResolvedValueOnce(page([item("so-renda", "INCOME", today)]));
    rerender(<TimelineView from="2026-12-01" to="2026-12-09" types={["INCOME"]} q="" hasFilters onClearFilters={clear} />);
    await screen.findByText("so-renda");
    expect(screen.queryByText("a1")).toBeNull();
    expect(screen.queryByText("a2")).toBeNull();
    expect(getTimeline.fn).toHaveBeenLastCalledWith("2026-12-01", "2026-12-09", { types: ["INCOME"], q: "" });
  });

  it("vazio com filtro mostra mensagem e Limpar filtros", async () => {
    getTimeline.fn.mockResolvedValue(page([]));
    clear.mockClear();
    renderView("2026-12-01", "2026-12-09", { q: "zzz", hasFilters: true });
    expect(await screen.findByText("Nenhum evento com esses filtros")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Limpar filtros" }));
    expect(clear).toHaveBeenCalledTimes(1);
  });

  it("vazio sem filtro mostra o texto do período", async () => {
    getTimeline.fn.mockResolvedValue(page([]));
    renderView();
    expect(await screen.findByText("Nenhum evento no período selecionado.")).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Limpar filtros" })).toBeNull();
  });

  describe("acessibilidade", () => {
    const live = () => document.querySelector('[aria-live="polite"]') as HTMLElement;

    it("anuncia o resultado na mesma região ao trocar o filtro", async () => {
      getTimeline.fn
        .mockResolvedValueOnce(page([item("a", "EXPENSE", today), item("b", "EXPENSE", today), item("c", "EXPENSE", today)]))
        .mockResolvedValueOnce(page([item("a", "EXPENSE", today), item("b", "EXPENSE", today)]));
      const { rerender } = renderView();
      const region = live();
      await waitFor(() => expect(region.textContent).toBe("3 eventos"));
      rerender(<TimelineView from="2026-12-01" to="2026-12-09" types={["EXPENSE"]} q="" hasFilters onClearFilters={clear} />);
      await waitFor(() => expect(live().textContent).toBe("2 eventos"));
      expect(live()).toBe(region);
    });

    it("anuncia singular e nenhum resultado", async () => {
      getTimeline.fn.mockResolvedValueOnce(page([item("a", "EXPENSE", today)]));
      renderView();
      await waitFor(() => expect(live().textContent).toBe("1 evento"));
      cleanup();
      getTimeline.fn.mockResolvedValueOnce(page([]));
      renderView();
      await waitFor(() => expect(live().textContent).toBe("Nenhum evento encontrado"));
    });

    it("Carregar mais anuncia a quantidade e mantém o foco com mais páginas", async () => {
      getTimeline.fn
        .mockResolvedValueOnce(page([item("a", "EXPENSE", today)], "c1"))
        .mockResolvedValueOnce(page([item("b", "EXPENSE", today), item("c", "EXPENSE", today)], "c2"));
      renderView();
      const btn = await screen.findByRole("button", { name: "Carregar mais" });
      btn.focus();
      fireEvent.click(btn);
      await waitFor(() => expect(live().textContent).toBe("2 eventos carregados"));
      expect(document.activeElement).toBe(screen.getByRole("button", { name: "Carregar mais" }));
    });

    it("região live fica vazia durante o skeleton", async () => {
      getTimeline.fn.mockReturnValue(new Promise(() => {}));
      renderView();
      expect(screen.getByRole("status")).toBeTruthy();
      expect(live().textContent).toBe("");
    });

    it("clicar em Carregar mais durante o carregamento não dispara segunda consulta", async () => {
      let resolveMore!: (p: TimelinePageDTO) => void;
      getTimeline.fn
        .mockResolvedValueOnce(page([item("a", "EXPENSE", today)], "c1"))
        .mockReturnValueOnce(new Promise<TimelinePageDTO>((r) => (resolveMore = r)));
      renderView();
      const btn = await screen.findByRole("button", { name: "Carregar mais" });
      fireEvent.click(btn);
      fireEvent.click(btn);
      expect(getTimeline.fn).toHaveBeenCalledTimes(2);
      await act(async () => resolveMore(page([item("b", "EXPENSE", today)], null)));
    });

    it("move o foco ao título quando o feed acaba", async () => {
      getTimeline.fn
        .mockResolvedValueOnce(page([item("a", "EXPENSE", today)], "c1"))
        .mockResolvedValueOnce(page([item("b", "EXPENSE", today)], null));
      renderView();
      const btn = await screen.findByRole("button", { name: "Carregar mais" });
      btn.focus();
      fireEvent.click(btn);
      await waitFor(() => expect(screen.queryByRole("button", { name: "Carregar mais" })).toBeNull());
      expect(document.activeElement).toBe(screen.getByRole("heading", { level: 2, name: "Linha do tempo" }));
    });

    it("vazio sem filtro oferece Registrar gasto só com onRegister", async () => {
      getTimeline.fn.mockResolvedValue(page([]));
      const onRegister = vi.fn();
      renderView("2026-12-01", "2026-12-09", { onRegister });
      fireEvent.click(await screen.findByRole("button", { name: "Registrar gasto" }));
      expect(onRegister).toHaveBeenCalledTimes(1);
      cleanup();
      renderView();
      await screen.findByText("Nenhum evento no período selecionado.");
      expect(screen.queryByRole("button", { name: "Registrar gasto" })).toBeNull();
    });

    it("vazio com filtro não oferece Registrar gasto e expõe Limpar filtros", async () => {
      getTimeline.fn.mockResolvedValue(page([]));
      renderView("2026-12-01", "2026-12-09", { hasFilters: true, onRegister: vi.fn() });
      expect(await screen.findByRole("button", { name: "Limpar filtros" })).toBeTruthy();
      expect(screen.queryByRole("button", { name: "Registrar gasto" })).toBeNull();
    });

    it("lista semântica por dia", async () => {
      getTimeline.fn.mockResolvedValue(page([item("a", "EXPENSE", today), item("b", "EXPENSE", yesterday)]));
      renderView();
      await screen.findByText("a");
      expect(screen.getAllByRole("list")).toHaveLength(2);
      expect(screen.getAllByRole("listitem")).toHaveLength(2);
      expect(screen.getAllByRole("heading", { level: 3 })).toHaveLength(2);
    });
  });

  describe("faixa de resumo", () => {
    const strip = () => screen.getByRole("group", { name: "Resumo do período" });

    it("mostra Entradas, Saídas e Saldo da primeira página", async () => {
      getTimeline.fn.mockResolvedValue(
        page([item("Mercado", "EXPENSE", today, { amount: money("1.00") })], null, totalsOf("5200.00", "1842.30", "3357.70")),
      );
      renderView();
      await screen.findByText("Mercado");
      expect(norm(strip().textContent)).toContain("Entradas R$ 5.200,00");
      expect(norm(strip().textContent)).toContain("Saídas R$ 1.842,30");
      expect(norm(strip().textContent)).toContain("Saldo R$ 3.357,70");
    });

    it("saldo negativo usa o sinal −", async () => {
      getTimeline.fn.mockResolvedValue(page([], null, totalsOf("0.00", "120.00", "-120.00")));
      renderView();
      await waitFor(() => expect(norm(strip().textContent)).toContain("Saldo −R$ 120,00"));
    });

    it("feed vazio mostra R$ 0,00 nos três", async () => {
      getTimeline.fn.mockResolvedValue(page([], null, totalsOf("0.00", "0.00", "0.00")));
      renderView();
      await screen.findByText("Nenhum evento no período selecionado.");
      expect(norm(strip().textContent).match(/R\$ 0,00/g)).toHaveLength(3);
    });

    it("mostra esqueleto em carregamento e nenhum valor em erro", async () => {
      getTimeline.fn.mockReturnValueOnce(new Promise(() => undefined));
      const { unmount } = renderView();
      expect(screen.queryByRole("group", { name: "Resumo do período" })).toBeNull();
      expect(document.querySelector("[data-summary-skeleton]")).toBeTruthy();
      unmount();
      getTimeline.fn.mockRejectedValue(new Error("x"));
      renderView();
      await screen.findByText(/Não foi possível carregar a linha do tempo/);
      expect(screen.queryByRole("group", { name: "Resumo do período" })).toBeNull();
      expect(document.body.textContent).not.toContain("Entradas");
    });

    it("carregar mais não muda a faixa", async () => {
      getTimeline.fn
        .mockResolvedValueOnce(page([item("a", "EXPENSE", today, { amount: money("1.00") })], "c1", totalsOf("0.00", "1842.30", "-1842.30")))
        .mockResolvedValueOnce(page([item("b", "EXPENSE", today, { amount: money("1.00") })], null, null));
      renderView();
      fireEvent.click(await screen.findByRole("button", { name: "Carregar mais" }));
      await screen.findByText("b");
      expect(norm(strip().textContent)).toContain("Saídas R$ 1.842,30");
    });

    it("trocar o filtro consulta de novo, atualiza a faixa e anuncia os totais", async () => {
      getTimeline.fn
        .mockResolvedValueOnce(page([], null, totalsOf("0.00", "10.00", "-10.00")))
        .mockResolvedValueOnce(page([], null, totalsOf("500.00", "0.00", "500.00")));
      const view = renderView();
      await waitFor(() => expect(norm(strip().textContent)).toContain("Saídas R$ 10,00"));
      view.rerender(<TimelineView from="2026-12-01" to="2026-12-09" types={["INCOME"]} q="" hasFilters onClearFilters={clear} />);
      await waitFor(() => expect(norm(strip().textContent)).toContain("Entradas R$ 500,00"));
      expect(getTimeline.fn).toHaveBeenLastCalledWith("2026-12-01", "2026-12-09", { types: ["INCOME"], q: "" });
      const live = document.querySelector('[aria-live="polite"]')!;
      expect(norm(live.textContent)).toContain("Entradas R$ 500,00");
      expect(norm(live.textContent)).toContain("Saldo R$ 500,00");
    });
  });
});

describe("TimelineView · itens expansíveis", () => {
  const env = (role: "OWNER" | "PARTICIPANT") => ({
    entry: {
      id: "m1",
      envelopeId: "env-1",
      kind: "EXPENSE" as const,
      amount: money("86.40"),
      occurredAt: "2026-11-20",
      description: "Mercado",
      authorId: "u1",
      createdAt: "2026-11-20T10:00:00Z",
    },
    envelopeName: "Alimentação",
    purpose: "LIMIT" as const,
    role,
  });
  const mercado = () => item("m1", "EXPENSE", "2026-11-20", { amount: money("86.40"), description: "Mercado", envelopeId: "env-1" });

  it("expande e recolhe com aria-expanded/aria-controls e mostra os detalhes", async () => {
    getTimeline.fn.mockResolvedValue(page([mercado()]));
    renderView("2026-11-01", "2026-11-30", { resolveEntry: () => env("OWNER") });
    const toggle = await screen.findByRole("button", { name: "Detalhes de Mercado" });
    expect(toggle.getAttribute("aria-expanded")).toBe("false");
    const panelId = toggle.getAttribute("aria-controls")!;
    expect(document.getElementById(panelId)).toBeNull();

    fireEvent.click(toggle);
    expect(toggle.getAttribute("aria-expanded")).toBe("true");
    const panel = document.getElementById(panelId)!;
    for (const text of ["Alimentação", "20/11/2026", "R$ 86,40", "Mercado"]) expect(norm(panel.textContent)).toContain(text);

    fireEvent.click(toggle);
    expect(toggle.getAttribute("aria-expanded")).toBe("false");
    expect(document.getElementById(panelId)).toBeNull();
    expect(getTimeline.fn).toHaveBeenCalledTimes(1);
  });

  // @testing-library/user-event não está instalado e o jsdom não converte Enter/Espaço em click:
  // o teste prova que o disclosure é um <button> nativo focável (que o navegador ativa por Enter no
  // keydown e por Espaço no keyup) e reproduz essa ativação para checar aria-expanded.
  it.each([
    ["Enter", "keyDown"],
    [" ", "keyUp"],
  ] as const)("teclado: foco no botão e tecla %j alterna aria-expanded", async (key, phase) => {
    getTimeline.fn.mockResolvedValue(page([mercado()]));
    renderView("2026-11-01", "2026-11-30", { resolveEntry: () => env("OWNER") });
    const toggle = await screen.findByRole("button", { name: "Detalhes de Mercado" });
    expect(toggle.tagName).toBe("BUTTON");
    expect(toggle.getAttribute("type")).toBe("button");
    expect(toggle.hasAttribute("disabled")).toBe(false);
    expect(toggle.getAttribute("tabindex")).not.toBe("-1");
    act(() => toggle.focus());
    expect(document.activeElement).toBe(toggle);

    for (const expected of ["true", "false"]) {
      fireEvent[phase](toggle, { key });
      fireEvent.click(toggle);
      expect(toggle.getAttribute("aria-expanded")).toBe(expected);
      expect(document.activeElement).toBe(toggle);
    }
  });

  it("não cria disclosure para renda, fechamento e gasto excluído", async () => {
    getTimeline.fn.mockResolvedValue(
      page([item("r", "INCOME", today, { amount: money("1.00") }), item("f", "MONTH_CLOSING", today), item("x", "EXPENSE_DELETED", today)]),
    );
    renderView();
    await screen.findByText("Renda extra");
    expect(screen.queryByRole("button", { name: /Detalhes/ })).toBeNull();
  });

  it("dono vê Editar, Excluir e Alterações e os callbacks recebem o item", async () => {
    const onEdit = vi.fn();
    const onDelete = vi.fn();
    const onRevisions = vi.fn();
    getTimeline.fn.mockResolvedValue(page([mercado()]));
    renderView("2026-11-01", "2026-11-30", { resolveEntry: () => env("OWNER"), onEdit, onDelete, onRevisions });
    fireEvent.click(await screen.findByRole("button", { name: "Detalhes de Mercado" }));
    fireEvent.click(screen.getByRole("button", { name: "Editar" }));
    fireEvent.click(screen.getByRole("button", { name: "Excluir" }));
    fireEvent.click(screen.getByRole("button", { name: "Alterações" }));
    expect(onEdit).toHaveBeenCalledWith(env("OWNER"), "m1");
    expect(onDelete).toHaveBeenCalledWith(env("OWNER"), "m1");
    expect(onRevisions).toHaveBeenCalledWith("m1", "Alimentação", "m1");
  });

  it("participante vê só detalhes e o link Abrir verba do mês do gasto", async () => {
    getTimeline.fn.mockResolvedValue(page([mercado()]));
    renderView("2026-11-01", "2026-11-30", { resolveEntry: () => env("PARTICIPANT") });
    fireEvent.click(await screen.findByRole("button", { name: "Detalhes de Mercado" }));
    for (const name of ["Editar", "Excluir", "Alterações"]) expect(screen.queryByRole("button", { name })).toBeNull();
    expect(screen.getByRole("link", { name: "Abrir verba" }).getAttribute("href")).toBe("/verbas?month=2026-11");
  });

  it("verba desconhecida: sem ações de gasto", async () => {
    getTimeline.fn.mockResolvedValue(page([mercado()]));
    renderView("2026-11-01", "2026-11-30", { resolveEntry: () => null });
    fireEvent.click(await screen.findByRole("button", { name: "Detalhes de Mercado" }));
    for (const name of ["Editar", "Excluir", "Alterações"]) expect(screen.queryByRole("button", { name })).toBeNull();
  });

  it("gasto editado oferece Alterações do entryId, sem link nem Editar", async () => {
    const onRevisions = vi.fn();
    getTimeline.fn.mockResolvedValue(
      page([item("ev1", "EXPENSE_EDITED", today, { amount: money("90.00"), description: "Mercado", entryId: "orig" })]),
    );
    renderView("2026-12-01", "2026-12-09", { onRevisions });
    fireEvent.click(await screen.findByRole("button", { name: "Detalhes de Mercado" }));
    expect(screen.queryByRole("button", { name: "Editar" })).toBeNull();
    expect(screen.queryByRole("link", { name: "Abrir verba" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Alterações" }));
    expect(onRevisions).toHaveBeenCalledWith("orig", undefined, "ev1");
  });

  it("vários itens ficam expandidos e o estado sobrevive a Carregar mais", async () => {
    getTimeline.fn
      .mockResolvedValueOnce(page([mercado(), item("m2", "EXPENSE", "2026-11-19", { amount: money("1.00"), description: "Pão" })], "c1"))
      .mockResolvedValueOnce(page([item("m3", "EXPENSE", "2026-11-18", { amount: money("2.00"), description: "Café" })]));
    renderView("2026-11-01", "2026-11-30");
    const a = await screen.findByRole("button", { name: "Detalhes de Mercado" });
    const b = screen.getByRole("button", { name: "Detalhes de Pão" });
    fireEvent.click(a);
    fireEvent.click(b);
    fireEvent.click(screen.getByRole("button", { name: "Carregar mais" }));
    await screen.findByRole("button", { name: "Detalhes de Café" });
    expect(a.getAttribute("aria-expanded")).toBe("true");
    expect(b.getAttribute("aria-expanded")).toBe("true");
  });

  it("refresh remonta o feed e recarrega com a nota no anúncio", async () => {
    getTimeline.fn.mockResolvedValue(page([mercado()]));
    const view = renderView("2026-11-01", "2026-11-30");
    await screen.findByRole("button", { name: "Detalhes de Mercado" });
    view.rerender(
      <TimelineView from="2026-11-01" to="2026-11-30" types={[]} q="" hasFilters={false} onClearFilters={clear} refresh={1} refreshNote="Gasto atualizado." />,
    );
    await waitFor(() => expect(getTimeline.fn).toHaveBeenCalledTimes(2));
    await waitFor(() => expect(norm(document.querySelector("[aria-live]")!.textContent)).toContain("Gasto atualizado. 1 evento"));
  });

  it("mostra cada valor na própria moeda e separa os subtotais do dia e do período", async () => {
    const gbp = (amount: string) => ({ amount, currency: "GBP" as const });
    getTimeline.fn.mockResolvedValue(
      page(
        [
          item("Mercado", "EXPENSE", today, { amount: money("86.40") }),
          item("Metrô", "EXPENSE", today, { amount: gbp("10.00") }),
          item("Museu", "EXPENSE", today, { amount: gbp("5.50") }),
        ],
        null,
        { ...totalsOf("0.00", "86.40", "-86.40"), foreignExpenses: [gbp("15.50")] },
      ),
    );
    renderView();

    const metro = (await screen.findByText("Metrô")).closest("li")!;
    expect(norm(metro.textContent)).toContain("− £ 10,00");
    const day = norm(screen.getAllByRole("heading", { level: 3 })[0].closest("section")!.textContent);
    expect(day).toContain("− R$ 86,40");
    expect(day).toContain("− £ 15,50");
    expect(day).not.toContain("101,90");
    const summary = norm(screen.getByRole("group", { name: "Resumo do período" }).textContent);
    expect(summary).toContain("R$ 86,40");
    expect(summary).toContain("£ 15,50");
  });

  it("sem gastos em outra moeda não mostra subtotal extra", async () => {
    getTimeline.fn.mockResolvedValue(
      page([item("Mercado", "EXPENSE", today, { amount: money("86.40") })], null, {
        ...totalsOf("0.00", "86.40", "-86.40"), foreignExpenses: [],
      }),
    );
    renderView();

    await screen.findByText("Mercado");
    expect(document.body.textContent).not.toMatch(/[€£]|US\$/);
  });
});
