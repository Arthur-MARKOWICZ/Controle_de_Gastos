import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import type { ApiClient, ExtraIncomeDTO } from "../../lib/api";
import { ExtraIncomePanel } from "./ExtraIncomePanel";

afterEach(cleanup);

const salary: ExtraIncomeDTO = {
  id: "x1", amount: "5000.00", currency: "BRL", description: "13º salário", date: "2026-12-20", competence: "2026-12",
};

function clientWith(entries: ExtraIncomeDTO[]) {
  return {
    listExtraIncome: vi.fn().mockResolvedValue({ entries, total: "5000.00", currency: "BRL" }),
    createExtraIncome: vi.fn().mockResolvedValue(salary),
    deleteExtraIncome: vi.fn().mockResolvedValue(undefined),
  } as unknown as ApiClient & Record<string, ReturnType<typeof vi.fn>>;
}

function renderPanel(client: ApiClient, onChanged = vi.fn()) {
  render(<ExtraIncomePanel client={client} month="2026-12" onChanged={onChanged} onClose={vi.fn()} />);
  return onChanged;
}

describe("ExtraIncomePanel", () => {
  it("lista as rendas do mês com o total", async () => {
    renderPanel(clientWith([salary]));

    expect(await screen.findByText("13º salário")).toBeDefined();
    expect(screen.getByText(/Total do mês/)).toBeDefined();
  });

  it("mostra estado vazio com a ação de registrar", async () => {
    renderPanel(clientWith([]));

    expect(await screen.findByText(/Nenhuma renda extra neste mês/)).toBeDefined();
    expect(screen.getByRole("button", { name: "Registrar renda extra" })).toBeDefined();
  });

  it("registra e avisa o resumo para recarregar", async () => {
    const client = clientWith([]);
    const onChanged = renderPanel(client);
    await screen.findByText(/Nenhuma renda extra/);

    fireEvent.change(screen.getByLabelText("Descrição"), { target: { value: "13º salário" } });
    fireEvent.change(screen.getByLabelText("Valor (BRL)"), { target: { value: "500000" } });
    fireEvent.change(screen.getByLabelText("Data"), { target: { value: "2026-12-20" } });
    fireEvent.click(screen.getByRole("button", { name: "Registrar renda extra" }));

    await waitFor(() => expect(client.createExtraIncome).toHaveBeenCalledWith({
      amount: "5000.00", description: "13º salário", date: "2026-12-20",
    }));
    await waitFor(() => expect(onChanged).toHaveBeenCalled());
  });

  it("valida valor e descrição sem chamar a API", async () => {
    const client = clientWith([]);
    renderPanel(client);
    await screen.findByText(/Nenhuma renda extra/);

    fireEvent.click(screen.getByRole("button", { name: "Registrar renda extra" }));

    expect(await screen.findByText("Informe um valor positivo")).toBeDefined();
    expect(screen.getByText("Informe uma descrição")).toBeDefined();
    expect(client.createExtraIncome).not.toHaveBeenCalled();
  });

  it("falha ao registrar mantém o formulário e mostra erro", async () => {
    const client = clientWith([]);
    (client.createExtraIncome as unknown as ReturnType<typeof vi.fn>).mockRejectedValue(new Error(""));
    renderPanel(client);
    await screen.findByText(/Nenhuma renda extra/);

    fireEvent.change(screen.getByLabelText("Descrição"), { target: { value: "PLR" } });
    fireEvent.change(screen.getByLabelText("Valor (BRL)"), { target: { value: "10000" } });
    fireEvent.click(screen.getByRole("button", { name: "Registrar renda extra" }));

    expect(await screen.findByText(/Tente novamente/)).toBeDefined();
    expect((screen.getByLabelText("Descrição") as HTMLInputElement).value).toBe("PLR");
  });

  it("remove só depois da confirmação", async () => {
    const client = clientWith([salary]);
    const onChanged = renderPanel(client);

    fireEvent.click(await screen.findByRole("button", { name: "Remover 13º salário" }));
    expect(client.deleteExtraIncome).not.toHaveBeenCalled();
    fireEvent.click(screen.getByRole("button", { name: "Confirmar remoção de 13º salário" }));

    await waitFor(() => expect(client.deleteExtraIncome).toHaveBeenCalledWith("x1"));
    await waitFor(() => expect(onChanged).toHaveBeenCalled());
  });
});
