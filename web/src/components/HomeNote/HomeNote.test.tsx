import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { HomeNote } from "./HomeNote";

const note = (text: string) => ({ text, updatedAt: null });

function setup(initial = "") {
  const client = {
    getUserNote: vi.fn().mockResolvedValue(note(initial)),
    updateUserNote: vi.fn((text: string) => Promise.resolve(note(text))),
  };
  render(<HomeNote client={client} />);
  return client;
}

async function settle() {
  await act(async () => {
    vi.advanceTimersByTime(0);
    await Promise.resolve();
  });
}

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  cleanup();
  vi.useRealTimers();
});

describe("HomeNote", () => {
  it("mostra a nota existente no campo rotulado", async () => {
    setup("Pagar IPTU dia 10");
    await settle();

    expect((screen.getByRole("textbox", { name: "Anotações" }) as HTMLTextAreaElement).value).toBe("Pagar IPTU dia 10");
  });

  it("sem nota mostra o campo vazio com a dica de uso", async () => {
    setup();
    await settle();

    expect((screen.getByRole("textbox", { name: "Anotações" }) as HTMLTextAreaElement).value).toBe("");
    expect(screen.queryByText(/Escreva o que quiser lembrar/)).not.toBeNull();
    expect(screen.queryByText("2000 caracteres restantes")).not.toBeNull();
  });

  it("falha ao carregar mostra erro com tentar de novo e depois o campo", async () => {
    const client = setup();
    client.getUserNote.mockReset().mockRejectedValueOnce(new Error("x")).mockResolvedValueOnce(note("ok"));
    cleanup();
    render(<HomeNote client={client} />);
    await settle();

    expect(screen.getByRole("alert").textContent).toContain("Não foi possível carregar as anotações");
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));
    await settle();
    expect((screen.getByRole("textbox", { name: "Anotações" }) as HTMLTextAreaElement).value).toBe("ok");
  });

  it("digitar salva sozinho e anuncia Salvando e Salvo na região de status", async () => {
    const client = setup("A");
    await settle();

    fireEvent.change(screen.getByRole("textbox", { name: "Anotações" }), { target: { value: "AB" } });
    expect(screen.getByRole("status").textContent).toContain("Salvando…");
    await act(async () => {
      vi.advanceTimersByTime(800);
      await Promise.resolve();
    });

    expect(client.updateUserNote).toHaveBeenCalledWith("AB");
    expect(screen.getByRole("status").textContent).toContain("Salvo");
  });

  it("erro de gravação aparece em texto, mantém o texto e permite tentar de novo", async () => {
    const client = setup("A");
    await settle();
    client.updateUserNote.mockRejectedValueOnce(new Error("x"));

    fireEvent.change(screen.getByRole("textbox", { name: "Anotações" }), { target: { value: "AB" } });
    await act(async () => {
      vi.advanceTimersByTime(800);
      await Promise.resolve();
    });

    expect(screen.getByRole("status").textContent).toContain("Não foi possível salvar");
    expect((screen.getByRole("textbox", { name: "Anotações" }) as HTMLTextAreaElement).value).toBe("AB");
    fireEvent.click(screen.getByRole("button", { name: "Tentar novamente" }));
    await act(async () => { await Promise.resolve(); });
    expect(screen.getByRole("status").textContent).toContain("Salvo");
  });

  it("limita o campo a 2.000 caracteres e indica o limite", async () => {
    setup("a".repeat(2000));
    await settle();

    expect(screen.getByRole("textbox", { name: "Anotações" }).getAttribute("maxlength")).toBe("2000");
    expect(screen.queryByText("Limite de 2.000 caracteres atingido")).not.toBeNull();
  });
});
