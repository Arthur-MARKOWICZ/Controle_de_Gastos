import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { AuthRequiredError, ControleGastosApiClient, TemporaryApiError } from "./api-client.js";
import { FileSessionStore, MemorySessionStore, type McpSession } from "./session-store.js";

const SESSION: McpSession = {
  accessToken: "access-0",
  refreshToken: "refresh-0",
  refreshCookieName: "refresh_token",
  apiBaseUrl: "http://api.test",
};

const json = (status: number, body: unknown, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json", ...headers } });

function clientFor(store: MemorySessionStore | FileSessionStore, fetchImpl: typeof fetch) {
  return new ControleGastosApiClient({ apiBaseUrl: "http://api.test", sessionStore: store, fetchImpl });
}

describe("renovação tolerante a falhas transitórias", () => {
  it("erro de rede no refresh preserva a sessão e devolve erro temporário", async () => {
    const store = new MemorySessionStore(SESSION);
    const fetchImpl = vi
      .fn()
      .mockResolvedValueOnce(json(401, {}))
      .mockRejectedValueOnce(new TypeError("fetch failed"));

    await expect(clientFor(store, fetchImpl).getUserEmail()).rejects.toBeInstanceOf(TemporaryApiError);

    expect(store.load()).toEqual(SESSION);
  });

  it("5xx no refresh preserva a sessão", async () => {
    const store = new MemorySessionStore(SESSION);
    const fetchImpl = vi.fn().mockResolvedValueOnce(json(401, {})).mockResolvedValueOnce(json(503, {}));

    await expect(clientFor(store, fetchImpl).getUserEmail()).rejects.toBeInstanceOf(TemporaryApiError);

    expect(store.load()).toEqual(SESSION);
  });

  it("erro de rede na chamada comum preserva a sessão", async () => {
    const store = new MemorySessionStore(SESSION);
    const fetchImpl = vi.fn().mockRejectedValue(new TypeError("fetch failed"));

    await expect(clientFor(store, fetchImpl).getUserEmail()).rejects.toBeInstanceOf(TemporaryApiError);

    expect(store.load()).toEqual(SESSION);
  });

  it.each([400, 401])("refresh rejeitado com %i apaga a sessão e pede pareamento", async (status) => {
    const store = new MemorySessionStore(SESSION);
    const fetchImpl = vi.fn().mockResolvedValueOnce(json(401, {})).mockResolvedValueOnce(json(status, {}));

    await expect(clientFor(store, fetchImpl).getUserEmail()).rejects.toBeInstanceOf(AuthRequiredError);

    expect(store.load()).toBeNull();
  });
});

describe("dois processos renovando a mesma sessão", () => {
  let dir: string;
  beforeEach(() => {
    dir = mkdtempSync(join(tmpdir(), "cg-refresh-lock-"));
  });
  afterEach(() => rmSync(dir, { recursive: true, force: true }));

  it("ambos seguem autenticados: o segundo relê o arquivo em vez de reusar o refresh antigo", async () => {
    const path = join(dir, "sessao.json");
    new FileSessionStore(path).save(SESSION);
    // API de mentira: o refresh rotaciona e o refresh antigo revoga a sessão (REFRESH_REUSE).
    const api = { access: "access-expirado", refresh: "refresh-0", revoked: false, refreshCalls: 0 };
    const fetchImpl = vi.fn(async (url: string | URL | Request, init?: RequestInit) => {
      const target = String(url);
      if (target.endsWith("/auth/refresh")) {
        api.refreshCalls += 1;
        await new Promise((resolve) => setTimeout(resolve, 40));
        const cookie = new Headers(init?.headers).get("Cookie");
        if (api.revoked || cookie !== `refresh_token=${api.refresh}`) {
          api.revoked = true;
          return json(401, {});
        }
        api.refresh = `refresh-${api.refreshCalls}`;
        api.access = `access-${api.refreshCalls}`;
        return json(200, { accessToken: api.access }, { "Set-Cookie": `refresh_token=${api.refresh}; Path=/api/v1/auth; HttpOnly` });
      }
      const bearer = new Headers(init?.headers).get("Authorization");
      return bearer === `Bearer ${api.access}` && !api.revoked ? json(200, { email: "ana@example.com" }) : json(401, {});
    }) as unknown as typeof fetch;

    const first = clientFor(new FileSessionStore(path), fetchImpl);
    const second = clientFor(new FileSessionStore(path), fetchImpl);
    const results = await Promise.all([first.getUserEmail(), second.getUserEmail()]);

    expect(results).toEqual([{ email: "ana@example.com" }, { email: "ana@example.com" }]);
    expect(api.revoked).toBe(false);
    expect(api.refreshCalls).toBe(1);
    expect(new FileSessionStore(path).load()?.refreshToken).toBe("refresh-1");
  });
});
