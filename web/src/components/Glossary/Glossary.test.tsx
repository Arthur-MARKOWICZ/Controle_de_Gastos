import { cleanup, render, screen, within } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { Glossary } from "./Glossary";

afterEach(cleanup);

/** Conteúdo estático: os testes garantem que todo tipo de verba da API está explicado. */
describe("Glossary", () => {
  it("explica os conceitos centrais", () => {
    render(<Glossary />);

    const core = within(screen.getByLabelText("Conceitos centrais"));
    expect(core.getAllByRole("term").map((t) => t.textContent)).toEqual(["Verba", "Não alocado", "Saldo acumulado", "Reiniciar meta", "Acerto de contas"]);
  });

  it("explica os seis tipos de verba aceitos pela API", () => {
    render(<Glossary />);

    const types = within(screen.getByLabelText("Tipos de verba"));
    expect(types.getAllByRole("term")).toHaveLength(6);
  });

  it("explica que a viagem não usa a renda mensal e tem uma só moeda", () => {
    render(<Glossary />);

    const travel = screen.getByText("Viagem").closest("div");
    expect(travel?.textContent).toMatch(/renda/i);
    expect(travel?.textContent).toMatch(/moeda/i);
  });

  it("explica que a meta de aporte acumula por mês e como reiniciá-la", () => {
    render(<Glossary />);

    const goal = screen.getByText("Meta de aporte").closest("div");
    expect(goal?.textContent).toMatch(/acumula mês a mês/);
    const reset = screen.getByText("Reiniciar meta").closest("div");
    expect(reset?.textContent).toMatch(/descarta o pendente/);
    expect(reset?.textContent).toMatch(/mês atual/);
    expect(reset?.textContent).toMatch(/lançamentos/);
  });

  it("todo termo tem uma descrição não vazia", () => {
    render(<Glossary />);

    screen.getAllByRole("definition").forEach((d) => expect(d.textContent?.trim().length).toBeGreaterThan(10));
  });
});
