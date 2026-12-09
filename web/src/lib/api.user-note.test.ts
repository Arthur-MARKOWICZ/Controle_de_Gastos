import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { createApiClient } from "./api";

function clientReturning(response: Response) {
  const request = vi.fn().mockResolvedValue(response);
  return { api: createApiClient({ request } as unknown as AuthClient), request };
}

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

describe("API da anotação", () => {
  it("lê a nota", async () => {
    const note = { text: "Pagar IPTU dia 10", updatedAt: "2026-11-24T12:00:00Z" };
    const { api, request } = clientReturning(json(200, note));

    await expect(api.getUserNote()).resolves.toEqual(note);
    expect(request).toHaveBeenCalledWith("/api/v1/users/me/note");
  });

  it("grava o texto inteiro com PUT", async () => {
    const { api, request } = clientReturning(json(200, { text: "B", updatedAt: "2026-11-24T12:00:00Z" }));

    await api.updateUserNote("B");

    expect(request).toHaveBeenCalledWith("/api/v1/users/me/note", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "B" }),
    });
  });
});
