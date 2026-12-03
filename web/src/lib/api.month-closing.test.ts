import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { ApiError, createApiClient, type MonthClosingDTO } from "./api";

function jsonResponse(status: number, body: unknown, headers: Record<string, string> = {}): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", ...headers },
  });
}

function clientReturning(...responses: Array<Response | Error>) {
  const request = vi.fn();
  for (const response of responses) {
    if (response instanceof Error) request.mockRejectedValueOnce(response);
    else request.mockResolvedValueOnce(response);
  }
  const api = createApiClient({ request } as unknown as AuthClient);
  return { api, request };
}

const sampleClosing: MonthClosingDTO = {
  month: "2026-10",
  pending: true,
  summary: {
    income: "5000.00",
    expenses: "1200.00",
    applied: "800.00",
    netBalance: "3000.00",
  },
  signals: [
    { kind: "UNALLOCATED_INCOME", amount: "100.00" },
    { kind: "LIMIT_UNUSED", envelopeId: "lim-1", name: "Lazer", amount: "80.00" },
    { kind: "GOAL_UNDERFUNDED", envelopeId: "goal-1", name: "Investimentos", amount: "150.00" },
  ],
  overruns: [
    { envelopeId: "lim-2", name: "Combustível", purpose: "LIMIT", amount: "-40.00" },
  ],
};

describe("month-closing API client", () => {
  it("mapeia o DTO de GET /month-closing com summary, signals e overruns", async () => {
    const { api, request } = clientReturning(jsonResponse(200, sampleClosing));

    await expect(api.getMonthClosing()).resolves.toEqual(sampleClosing);
    expect(request).toHaveBeenCalledWith("/api/v1/month-closing");
  });

  it("codifica o mês na query de GET month-closing", async () => {
    const { api, request } = clientReturning(jsonResponse(200, { ...sampleClosing, pending: false }));

    await api.getMonthClosing("2026-09&x=1");

    expect(request).toHaveBeenCalledWith("/api/v1/month-closing?month=2026-09%26x%3D1");
  });

  it("envia POST ack sem corpo e resolve em 204", async () => {
    const { api, request } = clientReturning(new Response(null, { status: 204 }));

    await expect(api.acknowledgeMonthClosing("2026-10")).resolves.toBeUndefined();
    expect(request).toHaveBeenCalledWith("/api/v1/month-closing/2026-10/ack", { method: "POST" });
  });

  it("envia contributions e baseAdjustments em POST actions com money como string", async () => {
    const { api, request } = clientReturning(new Response(null, { status: 204 }));

    await api.postMonthClosingActions("2026-10", {
      contributions: [{ envelopeId: "goal-1", amount: "100.00" }],
      baseAdjustments: [{ envelopeId: "goal-1", newBaseAmount: "1600.00", version: 2 }],
    });

    expect(request).toHaveBeenCalledWith("/api/v1/month-closing/2026-10/actions", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        contributions: [{ envelopeId: "goal-1", amount: "100.00" }],
        baseAdjustments: [{ envelopeId: "goal-1", newBaseAmount: "1600.00", version: 2 }],
      }),
    });
  });

  it("propaga ApiError de 400 em actions", async () => {
    const { api } = clientReturning(
      jsonResponse(400, {
        status: 400,
        code: "INVALID_REQUEST",
        title: "Pedido inválido",
        detail: "LIMIT não aceita aporte no fechamento",
      }),
    );

    try {
      await api.postMonthClosingActions("2026-10", {
        contributions: [{ envelopeId: "lim-1", amount: "50.00" }],
      });
      throw new Error("deveria falhar");
    } catch (error) {
      expect(error).toBeInstanceOf(ApiError);
      expect((error as ApiError).status).toBe(400);
      expect((error as ApiError).message).toBe("LIMIT não aceita aporte no fechamento");
    }
  });
});
