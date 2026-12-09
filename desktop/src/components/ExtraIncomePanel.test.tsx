import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { ExtraIncomePanel } from "./ExtraIncomePanel";
import { installFakeIpc, resetIpc } from "../lib/test-ipc";

afterEach(() => {
  cleanup();
  resetIpc();
});

const LIST = "/api/v1/income/extra?month=2026-12";
const POST = "/api/v1/income/extra";
const salary = { id: "x1", amount: "5000.00", currency: "BRL", description: "13º salário", date: "2026-12-20", competence: "2026-12" };
const withSalary = { entries: [salary], total: "5000.00", currency: "BRL" };
const empty = { entries: [], total: "0.00", currency: "BRL" };

function mount(onChanged = vi.fn()) {
  render(<ExtraIncomePanel month="2026-12" onChanged={onChanged} onAuthRequired={() => {}} />);
  return onChanged;
}

describe("rendas extras no desktop", () => {
  it("lista as rendas do mês com o total", async () => {
    installFakeIpc().onApi(LIST, { status: 200, body: withSalary });
    mount();

    expect(await screen.findByText("13º salário")).toBeTruthy();
    expect(screen.getByText(/Total do mês/)).toBeTruthy();
  });

  it("registra, recarrega a lista e avisa o resumo", async () => {
    const user = userEvent.setup();
    const ipc = installFakeIpc()
      .onApi(LIST, { status: 200, body: empty })
      .onApi(POST, { status: 201, body: salary })
      .onApi(LIST, { status: 200, body: withSalary });
    const onChanged = mount();
    await screen.findByText(/Nenhuma renda extra/);

    await user.type(screen.getByLabelText("Descrição"), "13º salário");
    await user.type(screen.getByLabelText("Valor"), "500000");
    await user.clear(screen.getByLabelText("Data"));
    await user.type(screen.getByLabelText("Data"), "2026-12-20");
    await user.click(screen.getByRole("button", { name: "Registrar renda extra" }));

    await waitFor(() => expect(onChanged).toHaveBeenCalled());
    const post = ipc.apiCalls().find((c) => c.args.method === "POST");
    expect(JSON.parse(String(post?.args.body))).toEqual({ amount: "5000.00", description: "13º salário", date: "2026-12-20" });
    expect(await screen.findByText("13º salário")).toBeTruthy();
  });

  it("valida valor e descrição sem chamar a API", async () => {
    const user = userEvent.setup();
    const ipc = installFakeIpc().onApi(LIST, { status: 200, body: empty });
    mount();
    await screen.findByText(/Nenhuma renda extra/);

    await user.click(screen.getByRole("button", { name: "Registrar renda extra" }));

    expect((await screen.findByRole("alert")).textContent).toMatch(/valor/);
    expect(ipc.apiCalls().filter((c) => c.args.method === "POST")).toHaveLength(0);
  });

  it("falha ao registrar mantém os dados e mostra erro", async () => {
    const user = userEvent.setup();
    installFakeIpc()
      .onApi(LIST, { status: 200, body: empty })
      .onApi(POST, { status: 500, body: "" });
    mount();
    await screen.findByText(/Nenhuma renda extra/);

    await user.type(screen.getByLabelText("Descrição"), "PLR");
    await user.type(screen.getByLabelText("Valor"), "10000");
    await user.click(screen.getByRole("button", { name: "Registrar renda extra" }));

    expect((await screen.findByRole("alert")).textContent).toMatch(/falhou/);
    expect((screen.getByLabelText("Descrição") as HTMLInputElement).value).toBe("PLR");
  });

  it("remove só depois da confirmação", async () => {
    const user = userEvent.setup();
    const ipc = installFakeIpc()
      .onApi(LIST, { status: 200, body: withSalary })
      .onApi(`${POST}/x1`, { status: 204, body: "" })
      .onApi(LIST, { status: 200, body: empty });
    const onChanged = mount();

    await user.click(await screen.findByRole("button", { name: "Remover 13º salário" }));
    expect(ipc.apiCalls().filter((c) => c.args.method === "DELETE")).toHaveLength(0);
    await user.click(screen.getByRole("button", { name: "Confirmar remoção de 13º salário" }));

    await waitFor(() => expect(onChanged).toHaveBeenCalled());
    expect(ipc.apiCalls().filter((c) => c.args.method === "DELETE")).toHaveLength(1);
  });
});
