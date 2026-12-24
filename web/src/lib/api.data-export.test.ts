import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { ApiError, createApiClient } from "./api";

function clientReturning(response: Response) {
  const request = vi.fn().mockResolvedValue(response);
  return { api: createApiClient({ request } as unknown as AuthClient), request };
}

describe("API da cópia dos dados", () => {
  it("baixa /api/v1/privacy/export como blob", async () => {
    const { api, request } = clientReturning(new Response('{"identity":{}}', { status: 200 }));

    const blob = await api.exportPersonalData();

    expect(request).toHaveBeenCalledWith("/api/v1/privacy/export");
    expect(await blob.text()).toBe('{"identity":{}}');
  });

  it("resposta de erro rejeita em vez de virar arquivo", async () => {
    const { api } = clientReturning(new Response("{}", { status: 503 }));

    await expect(api.exportPersonalData()).rejects.toBeInstanceOf(ApiError);
  });
});
