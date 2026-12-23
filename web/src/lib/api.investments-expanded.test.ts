import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { ApiError, createApiClient } from "./api";

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

function clientReturning(response: Response) {
  const request = vi.fn().mockResolvedValue(response);
  return { api: createApiClient({ request } as unknown as AuthClient), request };
}

const money = (amount: string) => ({ amount, currency: "BRL" as const });
const post = (body: unknown) => ({
  method: "POST",
  headers: { "Content-Type": "application/json" },
  body: JSON.stringify(body),
});

describe("API da carteira ampliada", () => {
  it.each([
    ["listTreasuryBonds", "/api/v1/investments/treasury-bonds"],
    ["listTreasuryPositions", "/api/v1/investments/treasury-positions"],
    ["listSavingsDeposits", "/api/v1/investments/savings-deposits"],
    ["listIncomes", "/api/v1/investments/incomes"],
    ["getPortfolioEvolution", "/api/v1/investments/evolution"],
  ] as const)("%s faz GET em %s", async (method, url) => {
    const { api, request } = clientReturning(json(200, []));

    await expect(api[method]()).resolves.toEqual([]);
    expect(request).toHaveBeenCalledWith(url);
  });

  it.each([
    [
      "registerTreasuryPosition",
      "/api/v1/investments/treasury-positions",
      { type: "SELIC", maturityDate: "2031-03-01", quantity: "2.00", unitPrice: money("10000.00"), purchaseDate: "2026-01-05" },
    ],
    ["registerSavingsDeposit", "/api/v1/investments/savings-deposits", { amount: money("1000.00"), depositDate: "2026-09-26" }],
    [
      "registerIncome",
      "/api/v1/investments/incomes",
      { ticker: "ITUB4", type: "JCP", paymentDate: "2026-01-05", grossAmount: money("100.00") },
    ],
    [
      "compareProducts",
      "/api/v1/investments/comparisons",
      { amount: money("10000.00"), days: 365, items: [{ product: "SAVINGS" }] },
    ],
  ] as const)("%s faz POST em %s", async (method, url, body) => {
    const { api, request } = clientReturning(json(201, { id: "x" }));

    await (api[method] as (input: unknown) => Promise<unknown>)(body);

    expect(request).toHaveBeenCalledWith(url, post(body));
  });

  it.each([
    ["deleteTreasuryPosition", "/api/v1/investments/treasury-positions/a"],
    ["deleteSavingsDeposit", "/api/v1/investments/savings-deposits/a"],
    ["deleteIncome", "/api/v1/investments/incomes/a"],
  ] as const)("%s faz DELETE", async (method, url) => {
    const { api, request } = clientReturning(new Response(null, { status: 204 }));

    await api[method]("a");

    expect(request).toHaveBeenCalledWith(url, { method: "DELETE" });
  });

  it("propaga PREMIUM_REQUIRED como ApiError 403", async () => {
    const { api } = clientReturning(json(403, { code: "PREMIUM_REQUIRED", title: "Recurso premium" }));

    const failure = await api.getPortfolioEvolution().catch((error: unknown) => error);

    expect(failure).toBeInstanceOf(ApiError);
    expect((failure as ApiError).status).toBe(403);
  });
});
