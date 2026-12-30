import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { createApiClient } from "./api";

function clientReturning(body: unknown) {
  const request = vi.fn().mockResolvedValue(new Response(JSON.stringify(body), { status: 200 }));
  return { api: createApiClient({ request } as unknown as AuthClient), request };
}

const settlement = { currency: "EUR", balances: [], transfers: [] };

describe("ApiClient: acerto de viagem", () => {
  it("sem período, consulta a viagem inteira sem mandar from nem to", async () => {
    const { api, request } = clientReturning(settlement);

    await expect(api.getSettlement("trip")).resolves.toEqual(settlement);

    expect(request).toHaveBeenCalledWith("/api/v1/envelopes/trip/settlement");
  });

  it("com período, continua mandando from e to", async () => {
    const { api, request } = clientReturning(settlement);

    await api.getSettlement("casa", "2027-02-01", "2027-02-28");

    expect(request).toHaveBeenCalledWith("/api/v1/envelopes/casa/settlement?from=2027-02-01&to=2027-02-28");
  });
});
