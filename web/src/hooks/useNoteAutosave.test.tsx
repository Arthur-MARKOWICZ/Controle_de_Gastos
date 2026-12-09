import { act, renderHook } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useNoteAutosave } from "./useNoteAutosave";

const note = (text: string) => ({ text, updatedAt: "2026-11-24T12:00:00Z" });

function setup(initial = "A") {
  const api = {
    getUserNote: vi.fn().mockResolvedValue(note(initial)),
    updateUserNote: vi.fn((text: string) => Promise.resolve(note(text))),
  };
  const hook = renderHook(() => useNoteAutosave(api));
  return { api, ...hook };
}

async function flushPromises() {
  await act(async () => {
    vi.advanceTimersByTime(0); // dispara a carga inicial agendada pelo hook
    await Promise.resolve();
  });
}

beforeEach(() => vi.useFakeTimers());
afterEach(() => vi.useRealTimers());

describe("useNoteAutosave", () => {
  it("carrega a nota do servidor", async () => {
    const { result } = setup("Pagar IPTU");
    await flushPromises();

    expect(result.current.loadState).toBe("ready");
    expect(result.current.text).toBe("Pagar IPTU");
    expect(result.current.status).toBe("idle");
  });

  it("falha ao carregar e tenta de novo", async () => {
    const { api, result } = setup();
    api.getUserNote.mockReset().mockRejectedValueOnce(new Error("x")).mockResolvedValueOnce(note("ok"));
    await flushPromises();
    expect(result.current.loadState).toBe("error");

    act(() => result.current.reload());
    await flushPromises();
    expect(result.current.loadState).toBe("ready");
    expect(result.current.text).toBe("ok");
  });

  it("digitação contínua envia uma só gravação, 800 ms depois da última tecla", async () => {
    const { api, result } = setup();
    await flushPromises();

    act(() => result.current.setText("AB"));
    act(() => { vi.advanceTimersByTime(700); });
    act(() => result.current.setText("ABC"));
    act(() => { vi.advanceTimersByTime(799); });
    expect(api.updateUserNote).not.toHaveBeenCalled();
    expect(result.current.status).toBe("saving");

    act(() => { vi.advanceTimersByTime(1); });
    await flushPromises();

    expect(api.updateUserNote).toHaveBeenCalledTimes(1);
    expect(api.updateUserNote).toHaveBeenCalledWith("ABC");
    expect(result.current.status).toBe("saved");
  });

  it("mantém o texto digitado quando a gravação falha e permite tentar de novo", async () => {
    const { api, result } = setup();
    await flushPromises();
    api.updateUserNote.mockRejectedValueOnce(new Error("x"));

    act(() => result.current.setText("AB"));
    act(() => { vi.advanceTimersByTime(800); });
    await flushPromises();
    expect(result.current.status).toBe("error");
    expect(result.current.text).toBe("AB");

    act(() => result.current.retry());
    await flushPromises();
    expect(result.current.status).toBe("saved");
    expect(api.updateUserNote).toHaveBeenLastCalledWith("AB");
  });

  it("resposta de gravação antiga não marca salvo nem troca o texto quando há edição mais nova", async () => {
    const { api, result } = setup();
    await flushPromises();
    let release: (value: ReturnType<typeof note>) => void = () => {};
    api.updateUserNote.mockReturnValueOnce(new Promise((resolve) => { release = resolve; }));

    act(() => result.current.setText("AB"));
    act(() => { vi.advanceTimersByTime(800); });
    act(() => result.current.setText("ABC"));
    await act(async () => { release(note("AB")); await Promise.resolve(); });

    expect(result.current.text).toBe("ABC");
    expect(result.current.status).toBe("saving");

    act(() => { vi.advanceTimersByTime(800); });
    await flushPromises();
    expect(api.updateUserNote).toHaveBeenLastCalledWith("ABC");
    expect(result.current.status).toBe("saved");
  });

  it("serializa: a gravação mais nova só sai depois que a anterior termina", async () => {
    const { api, result } = setup();
    await flushPromises();
    let release: (value: ReturnType<typeof note>) => void = () => {};
    api.updateUserNote.mockReturnValueOnce(new Promise((resolve) => { release = resolve; }));

    act(() => result.current.setText("AB"));
    act(() => { vi.advanceTimersByTime(800); });
    act(() => result.current.setText("ABC"));
    act(() => { vi.advanceTimersByTime(800); });
    expect(api.updateUserNote).toHaveBeenCalledTimes(1);
    expect(api.updateUserNote).toHaveBeenLastCalledWith("AB");

    await act(async () => { release(note("AB")); await Promise.resolve(); });
    await flushPromises();
    expect(api.updateUserNote.mock.calls.map((c) => c[0])).toEqual(["AB", "ABC"]);
    expect(result.current.status).toBe("saved");
    expect(result.current.text).toBe("ABC");
  });

  it("se a primeira falha com texto novo pendente, ainda envia o novo", async () => {
    const { api, result } = setup();
    await flushPromises();
    let fail: (e: Error) => void = () => {};
    api.updateUserNote.mockReturnValueOnce(new Promise((_, reject) => { fail = reject; }));

    act(() => result.current.setText("AB"));
    act(() => { vi.advanceTimersByTime(800); });
    act(() => result.current.setText("ABC"));
    act(() => { vi.advanceTimersByTime(800); });
    await act(async () => { fail(new Error("x")); await Promise.resolve(); });
    await flushPromises();

    expect(api.updateUserNote.mock.calls.map((c) => c[0])).toEqual(["AB", "ABC"]);
    expect(result.current.status).toBe("saved");
  });

  it("flush no desmontar com gravação em voo envia o texto novo depois dela", async () => {
    const { api, result, unmount } = setup();
    await flushPromises();
    let release: (value: ReturnType<typeof note>) => void = () => {};
    api.updateUserNote.mockReturnValueOnce(new Promise((resolve) => { release = resolve; }));

    act(() => result.current.setText("AB"));
    act(() => { vi.advanceTimersByTime(800); });
    act(() => result.current.setText("ABC"));
    unmount();
    expect(api.updateUserNote).toHaveBeenCalledTimes(1);

    await act(async () => { release(note("AB")); await Promise.resolve(); });
    await act(async () => { await Promise.resolve(); });
    expect(api.updateUserNote.mock.calls.map((c) => c[0])).toEqual(["AB", "ABC"]);
  });

  it("envia a gravação pendente ao desmontar", async () => {
    const { api, result, unmount } = setup();
    await flushPromises();

    act(() => result.current.setText("AB"));
    unmount();

    expect(api.updateUserNote).toHaveBeenCalledWith("AB");
  });

  it("envia a gravação pendente no pagehide e não regrava sem edição", async () => {
    const { api, result } = setup();
    await flushPromises();

    act(() => { window.dispatchEvent(new Event("pagehide")); });
    expect(api.updateUserNote).not.toHaveBeenCalled();

    act(() => result.current.setText("AB"));
    act(() => { window.dispatchEvent(new Event("pagehide")); });
    expect(api.updateUserNote).toHaveBeenCalledTimes(1);
    act(() => { vi.advanceTimersByTime(1000); });
    expect(api.updateUserNote).toHaveBeenCalledTimes(1);
  });
});
