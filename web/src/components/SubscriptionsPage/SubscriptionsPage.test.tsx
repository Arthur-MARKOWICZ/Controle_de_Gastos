import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import axe from "axe-core";
import type { ReactNode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ToastProvider } from "../ui/ToastProvider";
import { SubscriptionsPage } from "./SubscriptionsPage";

const client = vi.hoisted(() => ({ request: vi.fn() }));

vi.mock("../../auth/auth-context", () => ({ useAuth: () => ({ client }) }));
vi.mock("../AppShell/AppShell", () => ({ AppShell: ({ children }: { children: ReactNode }) => <main>{children}</main> }));
vi.mock("../ui/Dialog", () => ({
  Dialog: ({ open, title, children }: { open: boolean; title: string; children: ReactNode }) =>
    open ? <div role="dialog" aria-label={title}>{children}</div> : null,
}));

const brl = (amount: string) => ({ amount, currency: "BRL" });
const netflix = {
  id: "r1", envelopeId: "e1", envelopeName: "Lazer", description: "Netflix", amount: brl("39.90"), dayOfMonth: 25,
  active: true, nextDueDate: "2026-12-25", priceIncrease: { previousAmount: brl("34.90"), newAmount: brl("39.90") },
};
const revista = { ...netflix, id: "r2", description: "Revista", active: false, priceIncrease: null };
const academia = { envelopeId: "e1", envelopeName: "Lazer", description: "Academia", amount: brl("99.90"), dayOfMonth: 8 };
const bill = {
  date: "2026-12-09", title: "Aluguel", envelopeId: "e2", envelopeName: "Casa", amount: brl("1800.00"), status: "PENDING",
};

type Server = { subscriptions: unknown[]; suggestions: unknown[]; bills: unknown[]; total: string };
let server: Server;

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

async function respond(url: string, init?: RequestInit) {
  if (url.endsWith("/suggestions/accept")) {
    server.suggestions = [];
    server.subscriptions = [...server.subscriptions, { ...netflix, id: "r3", description: "Academia", priceIncrease: null }];
    return json({ id: "r3" }, 201);
  }
  if (url.endsWith("/suggestions/dismiss")) {
    server.suggestions = [];
    return new Response(null, { status: 204 });
  }
  if (url.endsWith("/suggestions")) return json({ items: server.suggestions });
  if (url.includes("/subscriptions/calendar")) {
    const month = new URL(url, "http://x").searchParams.get("month");
    return json({ month, items: month === "2026-12" ? server.bills : [] });
  }
  if (url.endsWith("/api/v1/subscriptions") && !init?.method) {
    return json({ monthlyTotal: brl(server.total), items: server.subscriptions });
  }
  throw new Error(`requisição inesperada: ${url}`);
}

const problem = (status: number, code: string) => json({ status, code, detail: "d", title: "t" }, status);

function renderPage() {
  return render(<ToastProvider><SubscriptionsPage email="p@example.com" onLogout={vi.fn()} /></ToastProvider>);
}

function bodyOf(suffix: string) {
  const call = client.request.mock.calls.find(([url]) => String(url).endsWith(suffix));
  return JSON.parse(call![1].body);
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(new Date("2026-12-22T15:00:00Z"));
  server = { subscriptions: [netflix, revista], suggestions: [academia], bills: [bill], total: "39.90" };
  client.request.mockReset();
  client.request.mockImplementation(respond);
});

afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

describe("SubscriptionsPage", () => {
  it("mostra total mensal, lista com pausada e reajuste, e a conta com data e situação em texto", async () => {
    renderPage();

    const list = await screen.findByRole("region", { name: "Suas assinaturas" });
    await waitFor(() => expect(list.textContent).toContain("Netflix"));
    expect(list.textContent).toContain("Revista");
    expect(list.textContent).toContain("Pausada");
    expect(list.textContent).toMatch(/Reajuste/i);
    expect(list.textContent).toMatch(/R\$\s*34,90/);
    expect(screen.getByText(/Total mensal/i).parentElement!.textContent).toMatch(/R\$\s*39,90/);
    const bills = screen.getByRole("region", { name: "Contas do mês" });
    await waitFor(() => expect(bills.textContent).toContain("Aluguel"));
    expect(bills.textContent).toContain("09/12");
    expect(bills.textContent).toContain("Pendente");
  });

  it("navega entre os meses do calendário", async () => {
    renderPage();
    await screen.findByText("Aluguel");

    fireEvent.click(screen.getByRole("button", { name: "Próximo mês" }));

    await waitFor(() => expect(client.request.mock.calls.some(([url]) => String(url).includes("month=2027-01"))).toBe(true));
    await waitFor(() => expect(screen.queryByText("Aluguel")).toBeNull());
    fireEvent.click(screen.getByRole("button", { name: "Mês anterior" }));
    expect(await screen.findByText("Aluguel")).toBeDefined();
  });

  it("sem nada cadastrado explica como cadastrar uma recorrência", async () => {
    server = { subscriptions: [], suggestions: [], bills: [], total: "0.00" };
    renderPage();

    expect(await screen.findByText(/cadastr.*recorrência/i)).toBeDefined();
    const link = screen.getByRole("link", { name: "Ir para Verbas" });
    expect(link.getAttribute("href")).toBe("/verbas");
  });

  it("mostra o carregamento enquanto a API não responde", () => {
    client.request.mockImplementation(() => new Promise(() => undefined));
    renderPage();

    expect(screen.getByText(/Carregando/i)).toBeDefined();
  });

  it("erro oferece tentar novamente e recarrega", async () => {
    client.request.mockImplementation(async () => problem(500, "INTERNAL"));
    renderPage();
    const retry = await screen.findByRole("button", { name: "Tentar novamente" });
    client.request.mockImplementation(respond);

    fireEvent.click(retry);

    expect((await screen.findAllByText(/Netflix/)).length).toBeGreaterThan(0);
  });

  it("acesso negado informa que o recurso é premium, sem erro genérico", async () => {
    client.request.mockImplementation(async () => problem(403, "PREMIUM_REQUIRED"));
    renderPage();

    expect(await screen.findByText(/premium/i)).toBeDefined();
    expect(screen.queryByRole("button", { name: "Tentar novamente" })).toBeNull();
  });

  it("aceitar permite revisar valor e dia e move a sugestão para a lista", async () => {
    renderPage();
    const suggestions = await screen.findByRole("region", { name: "Sugestões" });
    fireEvent.click(await within(suggestions).findByRole("button", { name: /Aceitar/ }));
    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(/Valor/), { target: { value: "109,90" } });
    fireEvent.change(within(dialog).getByLabelText(/Dia/), { target: { value: "12" } });

    fireEvent.click(within(dialog).getByRole("button", { name: /Confirmar/ }));

    await waitFor(() => expect(screen.getByRole("region", { name: "Suas assinaturas" }).textContent).toContain("Academia"));
    expect(bodyOf("/suggestions/accept")).toEqual({
      envelopeId: "e1", description: "Academia", amount: brl("109.90"), dayOfMonth: 12,
    });
    expect(screen.queryByRole("button", { name: /Aceitar/ })).toBeNull();
  });

  it("ignorar remove a sugestão e ela não volta ao recarregar", async () => {
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: /Ignorar/ }));

    await waitFor(() => expect(screen.queryByText("Academia")).toBeNull());
    expect(bodyOf("/suggestions/dismiss")).toEqual({ envelopeId: "e1", description: "Academia" });
    cleanup();
    renderPage();
    await screen.findAllByText(/Netflix/);
    expect(screen.queryByText("Academia")).toBeNull();
  });

  it("não introduz violações de acessibilidade", async () => {
    renderPage();
    await screen.findByText("Aluguel");

    const result = await axe.run(document.body, { rules: { "color-contrast": { enabled: false } } });

    expect(result.violations).toEqual([]);
  });
});
