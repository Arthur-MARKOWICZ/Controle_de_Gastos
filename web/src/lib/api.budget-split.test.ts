import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { ApiError, createApiClient } from "./api";

function client(status: number, body: unknown) {
  const request = vi.fn().mockResolvedValue({ ok: status < 300, status, json: () => Promise.resolve(body) });
  return { request, api: createApiClient({ request } as unknown as AuthClient) };
}

const money = (amount: string) => ({ amount, currency: "BRL" as const });

const confirmation = {
  template: "CUSTOM" as const,
  parts: [{ name: "Casa", purpose: "FIXED" as const, wealthAllocation: false, percentage: 60 }],
  envelopes: [{ name: "Casa", purpose: "FIXED" as const, wealthAllocation: false, amount: money("600.00") }],
  expectedAvailable: money("1000.00"),
};

describe("divisão de renda na API", () => {
  it("consulta renda, disponível e divisão salva", async () => {
    const view = { income: money("5000.00"), available: money("3200.00"), split: null };
    const { api, request } = client(200, view);

    await expect(api.getBudgetSplit()).resolves.toEqual(view);
    expect(request.mock.calls[0][0]).toBe("/api/v1/envelopes/budget-split");
  });

  it("confirma a divisão mantendo os valores como string", async () => {
    const { api, request } = client(201, []);

    await api.confirmBudgetSplit(confirmation);

    const [path, init] = request.mock.calls[0];
    expect(path).toBe("/api/v1/envelopes/budget-split");
    expect(init.method).toBe("POST");
    expect(JSON.parse(init.body)).toEqual(confirmation);
  });

  it("expõe o código BUDGET_SPLIT_STALE", async () => {
    const { api } = client(409, { code: "BUDGET_SPLIT_STALE", detail: "O disponível mudou", title: "Conflito" });

    const error = await api.confirmBudgetSplit(confirmation).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).code).toBe("BUDGET_SPLIT_STALE");
  });
});
