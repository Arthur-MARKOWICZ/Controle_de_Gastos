import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, type ApiClient } from "../../lib/api";
import { SplitPanel } from "./SplitPanel";

// Spec ui-web/shared-envelope-management: "Split, settlement and approvals are shown from the API".
afterEach(cleanup);

const names = { u1: "a@example.com", u2: "b@example.com" };

describe("SplitPanel", () => {
  it("exibe percentual e partes em BRL a partir de strings decimais", async () => {
    const client = {
      getSplit: vi.fn().mockResolvedValue({
        percentage: "10.00",
        shares: [{ userId: "u1", share: "600.00" }, { userId: "u2", share: "400.00" }],
      }),
    } as unknown as ApiClient;

    render(<SplitPanel client={client} envelopeId="e1" month="2026-09" names={names} />);

    expect(await screen.findByText(/10,00\s?%/)).toBeDefined();
    expect(screen.getByText(/R\$\s600,00/)).toBeDefined();
    expect(screen.getByText(/R\$\s400,00/)).toBeDefined();
    expect(client.getSplit).toHaveBeenCalledWith("e1", "2026-09");
  });

  it("só mostra a renda de quem consentiu a exibição", async () => {
    const client = {
      getSplit: vi.fn().mockResolvedValue({
        percentage: "10.00",
        shares: [{ userId: "u1", share: "600.00", income: "6000.00" }, { userId: "u2", share: "400.00" }],
      }),
    } as unknown as ApiClient;

    render(<SplitPanel client={client} envelopeId="e1" month="2026-09" names={names} />);

    await screen.findByText(/R\$\s600,00/);
    expect(screen.getByText(/R\$\s6\.000,00/)).toBeDefined();
    expect(screen.queryByText(/R\$\s4\.000,00/)).toBeNull();
  });

  it("409 INCOME_CONSENT_MISSING lista quem precisa consentir, sem valores de renda", async () => {
    const client = {
      getSplit: vi.fn().mockRejectedValue(
        Object.assign(new ApiError(409, "INCOME_CONSENT_MISSING", "Falta consentimento", "Conflito"), {
          missingUserIds: ["u2"],
        }),
      ),
    } as unknown as ApiClient;

    render(<SplitPanel client={client} envelopeId="e1" month="2026-09" names={names} />);

    expect(await screen.findByText(/b@example.com/)).toBeDefined();
    expect(screen.queryByText(/a@example.com/)).toBeNull();
    expect(screen.queryByText(/R\$/)).toBeNull();
  });
});
