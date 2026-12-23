import { describe, expect, it, vi } from "vitest";
import { createApiClient } from "./api";

function client() {
  const request = vi.fn(async () => new Response("arquivo", { status: 200 }));
  return { request, api: createApiClient({ request } as never) };
}

describe("downloadReport — relatórios novos", () => {
  it("apoio ao IR envia ano e formato", async () => {
    const { request, api } = client();

    await api.downloadReport("tax-support", "2025-01-01", "2025-12-31", "pdf");

    expect(request).toHaveBeenCalledWith("/api/v1/reports/tax-support?year=2025&format=pdf");
  });

  it("resumo por período envia o intervalo", async () => {
    const { request, api } = client();

    await api.downloadReport("period-summary", "2026-01-01", "2026-12-31", "xlsx");

    expect(request).toHaveBeenCalledWith("/api/v1/reports/period-summary?from=2026-01-01&to=2026-12-31&format=xlsx");
  });
});
