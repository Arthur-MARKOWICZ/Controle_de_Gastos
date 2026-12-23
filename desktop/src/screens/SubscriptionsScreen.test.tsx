import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { SubscriptionsScreen } from "./SubscriptionsScreen";
import { installFakeIpc, resetIpc } from "../lib/test-ipc";

afterEach(() => {
  cleanup();
  resetIpc();
});

const LIST = "/api/v1/subscriptions";
const SUGGESTIONS = `${LIST}/suggestions`;
const ACCEPT = `${SUGGESTIONS}/accept`;
const DISMISS = `${SUGGESTIONS}/dismiss`;
const calendar = (month: string) => `${LIST}/calendar?month=${month}`;

const brl = (amount: string) => ({ amount, currency: "BRL" });
const netflix = {
  id: "r1", envelopeId: "e1", envelopeName: "Lazer", description: "Netflix", amount: brl("39.90"), dayOfMonth: 25,
  active: true, nextDueDate: "2026-12-25", priceIncrease: { previousAmount: brl("34.90"), newAmount: brl("39.90") },
};
const revista = { ...netflix, id: "r2", description: "Revista", active: false, priceIncrease: null };
const academia = { envelopeId: "e1", envelopeName: "Lazer", description: "Academia", amount: brl("99.90"), dayOfMonth: 8 };
const aluguel = {
  date: "2026-12-09", title: "Aluguel", envelopeId: "e2", envelopeName: "Casa", amount: brl("1800.00"), status: "PENDING",
};
const list = (...items: unknown[]) => ({ status: 200, body: { monthlyTotal: brl(items.length ? "39.90" : "0.00"), items } });
const items = (...values: unknown[]) => ({ status: 200, body: { items: values } });
const bills = (month: string, ...values: unknown[]) => ({ status: 200, body: { month, items: values } });

function server() {
  return installFakeIpc()
    .onApi(LIST, list(netflix, revista))
    .onApi(calendar("2026-12"), bills("2026-12", aluguel));
}

const onMonthChange = vi.fn();
function montar(month = "2026-12") {
  return render(
    <SubscriptionsScreen month={month} onMonthChange={onMonthChange} revision={0} onAuthRequired={() => {}} />,
  );
}

beforeEach(() => onMonthChange.mockReset());

describe("tela Assinaturas no desktop", () => {
  it("mostra total, lista com pausada e reajuste, e a conta com data e situação em texto", async () => {
    server().onApi(SUGGESTIONS, items());
    montar();

    const subscriptions = await screen.findByRole("region", { name: "Suas assinaturas" });
    await waitFor(() => expect(subscriptions.textContent).toContain("Netflix"));
    expect(subscriptions.textContent).toContain("Pausada");
    expect(subscriptions.textContent).toMatch(/Reajuste/i);
    expect(screen.getByText(/Total mensal/i).parentElement!.textContent).toMatch(/39,90/);
    const month = screen.getByRole("region", { name: "Contas do mês" });
    await waitFor(() => expect(month.textContent).toContain("Aluguel"));
    expect(month.textContent).toContain("09/12/2026");
    expect(month.textContent).toContain("Pendente");
  });

  it("navega entre os meses", async () => {
    server().onApi(SUGGESTIONS, items());
    montar();

    await userEvent.click(await screen.findByRole("button", { name: "Mês seguinte" }));

    expect(onMonthChange).toHaveBeenCalledWith("2027-01");
  });

  it("sem nada cadastrado explica como cadastrar uma recorrência", async () => {
    installFakeIpc().onApi(LIST, list()).onApi(SUGGESTIONS, items()).onApi(calendar("2026-12"), bills("2026-12"));
    montar();

    expect(await screen.findByText(/cadastr.*recorrência/i)).toBeTruthy();
  });

  it("premium negado informa o recurso, sem erro genérico", async () => {
    const denied = { status: 403, body: { code: "PREMIUM_REQUIRED", detail: "Acesso negado" } };
    installFakeIpc().onApi(LIST, denied).onApi(SUGGESTIONS, denied).onApi(calendar("2026-12"), denied);
    montar();

    expect(await screen.findByText(/premium/i)).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Tentar novamente" })).toBeNull();
  });

  it("carrega, falha e tenta novamente", async () => {
    const down = { status: 503, body: { detail: "Fora do ar" } };
    installFakeIpc()
      .onApi(LIST, down).onApi(LIST, list(netflix))
      .onApi(SUGGESTIONS, down).onApi(SUGGESTIONS, items())
      .onApi(calendar("2026-12"), down).onApi(calendar("2026-12"), bills("2026-12"));
    montar();
    expect(screen.getByText(/Carregando/i)).toBeTruthy();

    await userEvent.click(await screen.findByRole("button", { name: "Tentar novamente" }));

    expect(await screen.findByText("Netflix")).toBeTruthy();
  });

  it("aceita revisando valor e dia; a sugestão sai e entra na lista", async () => {
    const added = { ...netflix, id: "r3", description: "Academia", priceIncrease: null };
    const ipc = installFakeIpc()
      .onApi(LIST, list(netflix)).onApi(LIST, list(netflix, added))
      .onApi(SUGGESTIONS, items(academia)).onApi(SUGGESTIONS, items())
      .onApi(ACCEPT, { status: 201, body: { id: "r3" } })
      .onApi(calendar("2026-12"), bills("2026-12"));
    montar();

    await userEvent.click(await screen.findByRole("button", { name: "Aceitar Academia" }));
    const dialog = screen.getByRole("dialog");
    const amount = within(dialog).getByLabelText(/Valor/);
    await userEvent.clear(amount);
    await userEvent.type(amount, "10990");
    const day = within(dialog).getByLabelText(/Dia/);
    await userEvent.clear(day);
    await userEvent.type(day, "12");
    await userEvent.click(within(dialog).getByRole("button", { name: "Confirmar" }));

    await waitFor(() =>
      expect(screen.getByRole("region", { name: "Suas assinaturas" }).textContent).toContain("Academia"));
    expect(screen.queryByRole("button", { name: "Aceitar Academia" })).toBeNull();
    const post = ipc.apiCalls().find((call) => call.args.path === ACCEPT);
    expect(JSON.parse(String(post?.args.body))).toEqual({
      envelopeId: "e1", description: "Academia", amount: brl("109.90"), dayOfMonth: 12,
    });
  });

  it("ignora a sugestão e ela não volta", async () => {
    const ipc = server()
      .onApi(SUGGESTIONS, items(academia)).onApi(SUGGESTIONS, items())
      .onApi(DISMISS, { status: 204, body: "" });
    montar();

    await userEvent.click(await screen.findByRole("button", { name: "Ignorar Academia" }));

    await waitFor(() => expect(screen.queryByText("Academia")).toBeNull());
    const post = ipc.apiCalls().find((call) => call.args.path === DISMISS);
    expect(JSON.parse(String(post?.args.body))).toEqual({ envelopeId: "e1", description: "Academia" });
    cleanup();
    montar();
    await screen.findByText("Netflix");
    expect(screen.queryByText("Academia")).toBeNull();
  });
});
