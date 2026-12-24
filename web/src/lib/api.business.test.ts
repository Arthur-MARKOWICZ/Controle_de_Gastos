import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { createApiClient } from "./api";

function clientReturning(status: number, body?: unknown) {
  const response = new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
  const request = vi.fn().mockResolvedValue(response);
  return { api: createApiClient({ request } as unknown as AuthClient), request };
}

describe("API do negócio", () => {
  it("sem perfil (404) devolve null", async () => {
    const { api, request } = clientReturning(404, { status: 404 });

    await expect(api.getBusinessProfile()).resolves.toBeNull();
    expect(request).toHaveBeenCalledWith("/api/v1/business/profile");
  });

  it("salva o perfil com PUT", async () => {
    const profile = { type: "MEI" as const, openingDate: "2027-03-15", budgetMode: "SEPARATE" as const };
    const { api, request } = clientReturning(200, profile);

    await api.saveBusinessProfile(profile);

    expect(request).toHaveBeenCalledWith("/api/v1/business/profile", expect.objectContaining({
      method: "PUT", body: JSON.stringify(profile),
    }));
  });

  it.each([
    [true, "PUT"],
    [false, "DELETE"],
  ])("DAS pago=%s usa %s na competência", async (paid, method) => {
    const { api, request } = clientReturning(204);

    await api.setDasPaid("2027-01", paid);

    expect(request).toHaveBeenCalledWith("/api/v1/business/das/2027-01", expect.objectContaining({ method }));
  });
});
