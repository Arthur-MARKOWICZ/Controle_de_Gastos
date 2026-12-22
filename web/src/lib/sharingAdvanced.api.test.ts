import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { ApiError, createApiClient } from "./api";

// Contrato dos métodos de ApiClient da change add-advanced-shared-envelopes (ADR-0041).

function jsonResponse(status: number, body: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function clientReturning(response: Response) {
  const request = vi.fn().mockResolvedValue(response);
  return { api: createApiClient({ request } as unknown as AuthClient), request };
}

const E = "env-1";

describe("ApiClient: verbas compartilhadas avançadas", () => {
  it("lê as regras em GET /sharing-rules", async () => {
    const body = { splitMode: "EQUAL", approvalThreshold: null };
    const { api, request } = clientReturning(jsonResponse(200, body));

    await expect(api.getSharingRules(E)).resolves.toEqual(body);
    expect(request).toHaveBeenCalledWith(`/api/v1/envelopes/${E}/sharing-rules`);
  });

  it("lê o consentimento do próprio usuário em GET /participants/me/income-consent", async () => {
    const body = { useInSplit: true, showAmount: false };
    const { api, request } = clientReturning(jsonResponse(200, body));

    await expect(api.getIncomeConsent(E)).resolves.toEqual(body);
    expect(request).toHaveBeenCalledWith(`/api/v1/envelopes/${E}/participants/me/income-consent`);
  });

  it("grava as regras em PUT /sharing-rules com strings decimais", async () => {
    const body = { splitMode: "INCOME_PROPORTIONAL", approvalThreshold: "200.00" };
    const { api, request } = clientReturning(jsonResponse(200, body));

    await expect(api.updateSharingRules(E, body)).resolves.toEqual(body);
    expect(request).toHaveBeenCalledWith(
      `/api/v1/envelopes/${E}/sharing-rules`,
      expect.objectContaining({ method: "PUT", body: JSON.stringify(body) }),
    );
  });

  it("define o perfil do participante em PUT /participants/{userId}/profile", async () => {
    const body = { profile: "DEPENDENT", approvalLimit: "50.00", monthlyAllowance: "150.00" };
    const { api, request } = clientReturning(jsonResponse(200, { userId: "u3", email: "c@x.com", addedAt: "t", ...body }));

    await api.setParticipantProfile(E, "u3", body);

    expect(request).toHaveBeenCalledWith(
      `/api/v1/envelopes/${E}/participants/u3/profile`,
      expect.objectContaining({ method: "PUT", body: JSON.stringify(body) }),
    );
  });

  it("grava o consentimento de renda em PUT /participants/me/income-consent", async () => {
    const body = { useInSplit: true, showAmount: false };
    const { api, request } = clientReturning(jsonResponse(200, body));

    await api.updateIncomeConsent(E, body);

    expect(request).toHaveBeenCalledWith(
      `/api/v1/envelopes/${E}/participants/me/income-consent`,
      expect.objectContaining({ method: "PUT", body: JSON.stringify(body) }),
    );
  });

  it("consulta a divisão do mês em GET /split?month=", async () => {
    const body = { percentage: "10.00", shares: [{ userId: "u1", share: "600.00" }] };
    const { api, request } = clientReturning(jsonResponse(200, body));

    await expect(api.getSplit(E, "2026-09")).resolves.toEqual(body);
    expect(request).toHaveBeenCalledWith(`/api/v1/envelopes/${E}/split?month=2026-09`);
  });

  it("409 INCOME_CONSENT_MISSING vira ApiError com a lista de quem falta consentir", async () => {
    const { api } = clientReturning(
      jsonResponse(409, {
        status: 409, code: "INCOME_CONSENT_MISSING", title: "t", detail: "Falta consentimento",
        missingUserIds: ["u2"],
      }),
    );

    const error = await api.getSplit(E, "2026-09").catch((e: unknown) => e as ApiError);

    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).code).toBe("INCOME_CONSENT_MISSING");
    expect((error as ApiError).missingUserIds).toEqual(["u2"]);
  });

  it("consulta o acerto do período em GET /settlement?from=&to=", async () => {
    const body = { balances: [], transfers: [] };
    const { api, request } = clientReturning(jsonResponse(200, body));

    await expect(api.getSettlement(E, "2026-09-01", "2026-09-30")).resolves.toEqual(body);
    expect(request).toHaveBeenCalledWith(`/api/v1/envelopes/${E}/settlement?from=2026-09-01&to=2026-09-30`);
  });

  it("registra recebimento em POST /settlement/payments", async () => {
    const { api, request } = clientReturning(jsonResponse(201, {}));

    await api.registerSettlementPayment(E, { payerId: "u2", amount: "40.00" });

    expect(request).toHaveBeenCalledWith(
      `/api/v1/envelopes/${E}/settlement/payments`,
      expect.objectContaining({ method: "POST", body: JSON.stringify({ payerId: "u2", amount: "40.00" }) }),
    );
  });

  it("lista, aprova e rejeita pendências em /approvals", async () => {
    const { api, request } = clientReturning(jsonResponse(200, { items: [] }));

    await api.listApprovals(E);
    expect(request).toHaveBeenLastCalledWith(`/api/v1/envelopes/${E}/approvals`);

    request.mockResolvedValue(jsonResponse(200, { id: "p1", status: "APPROVED" }));
    await api.approveExpense(E, "p1");
    expect(request).toHaveBeenLastCalledWith(
      `/api/v1/envelopes/${E}/approvals/p1/approve`,
      expect.objectContaining({ method: "POST" }),
    );

    request.mockResolvedValue(jsonResponse(200, { id: "p1", status: "REJECTED" }));
    await api.rejectExpense(E, "p1");
    expect(request).toHaveBeenLastCalledWith(
      `/api/v1/envelopes/${E}/approvals/p1/reject`,
      expect.objectContaining({ method: "POST" }),
    );
  });
});
