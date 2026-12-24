import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { DataExportPanel } from "./DataExportPanel";

const exportPersonalData = vi.fn();

vi.mock("../../auth/auth-context", () => ({ useAuth: () => ({ client: {} }) }));
vi.mock("../../lib/api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("../../lib/api")>()),
  createApiClient: () => ({ exportPersonalData }),
}));

const createObjectURL = vi.fn(() => "blob:copia");
let downloads: string[] = [];

beforeEach(() => {
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(new Date("2026-12-23T15:00:00Z"));
  downloads = [];
  exportPersonalData.mockReset().mockResolvedValue(new Blob(["{}"], { type: "application/json" }));
  createObjectURL.mockClear();
  vi.stubGlobal("URL", { createObjectURL, revokeObjectURL: vi.fn() });
  vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (this: HTMLAnchorElement) {
    downloads.push(this.download);
  });
});

afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

const ask = () => fireEvent.click(screen.getByRole("button", { name: "Baixar cópia dos meus dados" }));

describe("DataExportPanel", () => {
  it("avisa sobre dados financeiros e restauração antes de baixar", () => {
    render(<DataExportPanel />);
    ask();

    expect(screen.getByText(/dados financeiros/i)).toBeDefined();
    expect(screen.getByText(/restaura/i)).toBeDefined();
    expect(exportPersonalData).not.toHaveBeenCalled();
  });

  it("baixa o JSON datado após a confirmação", async () => {
    render(<DataExportPanel />);
    ask();
    fireEvent.click(screen.getByRole("button", { name: "Baixar" }));

    await waitFor(() => expect(downloads).toEqual(["verbas-meus-dados-2026-12-23.json"]));
  });

  it("cancelar não pede a exportação", () => {
    render(<DataExportPanel />);
    ask();
    fireEvent.click(screen.getByRole("button", { name: "Cancelar" }));

    expect(exportPersonalData).not.toHaveBeenCalled();
  });

  it("falha mostra erro e não entrega arquivo", async () => {
    exportPersonalData.mockRejectedValueOnce(new Error("500"));
    render(<DataExportPanel />);
    ask();
    fireEvent.click(screen.getByRole("button", { name: "Baixar" }));

    expect(await screen.findByText(/não foi possível/i)).toBeDefined();
    expect(createObjectURL).not.toHaveBeenCalled();
    expect(downloads).toEqual([]);
  });
});
