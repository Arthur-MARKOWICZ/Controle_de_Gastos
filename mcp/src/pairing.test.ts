import { existsSync, mkdtempSync, readFileSync, rmSync, statSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ControleGastosApiClient } from "./api-client.js";
import { runPairCli } from "./pair-cli.js";
import { MemorySessionStore } from "./session-store.js";

const DEVICE_SECRET = "segredo-de-dispositivo-que-nunca-aparece";
const ACCESS = "jwt.access.secreto";
const REFRESH = "refresh-opaco-secreto";

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
const started = () => json(201, { userCode: "ABCD-2345", deviceSecret: DEVICE_SECRET, expiresIn: 600, interval: 5 });
const pending = () => json(400, { code: "AUTHORIZATION_PENDING" });
const approved = () =>
  json(200, { accessToken: ACCESS, tokenType: "Bearer", expiresIn: 3600, refreshToken: REFRESH, refreshCookieName: "refresh_token" });

/** Relógio que anda 5 s a cada leitura, para o laço de polling terminar nos testes. */
function ticking() {
  let t = 0;
  return () => (t += 5000);
}

describe("pareamento no cliente", () => {
  it("devolve só código e link, e salva a sessão ao ser aprovado", async () => {
    const fetchImpl = vi.fn().mockResolvedValueOnce(started()).mockResolvedValueOnce(pending()).mockResolvedValueOnce(approved());
    const store = new MemorySessionStore();
    const client = new ControleGastosApiClient({
      apiBaseUrl: "http://api.test", webBaseUrl: "http://web.test", agentLabel: "Cursor em notebook",
      sessionStore: store, fetchImpl, sleep: async () => undefined, now: ticking(),
    });

    const attempt = await client.beginPairing();

    expect(attempt.userCode).toBe("ABCD-2345");
    expect(attempt.approvalUrl).toBe("http://web.test/conta/agentes?codigo=ABCD-2345");
    expect(JSON.stringify(attempt)).not.toContain(DEVICE_SECRET);
    expect(JSON.parse(String(fetchImpl.mock.calls[0][1].body))).toEqual({ label: "Cursor em notebook" });
    expect(await attempt.wait()).toBe("approved");
    expect(store.load()).toEqual({
      accessToken: ACCESS, refreshToken: REFRESH, refreshCookieName: "refresh_token", apiBaseUrl: "http://api.test",
    });
  });

  it("respeita SLOW_DOWN aumentando o intervalo e informa recusa sem salvar sessão", async () => {
    const fetchImpl = vi.fn()
      .mockResolvedValueOnce(started())
      .mockResolvedValueOnce(json(429, { code: "SLOW_DOWN" }))
      .mockResolvedValueOnce(json(400, { code: "ACCESS_DENIED" }));
    const sleep = vi.fn(async () => undefined);
    const store = new MemorySessionStore();
    const client = new ControleGastosApiClient({
      apiBaseUrl: "http://api.test", sessionStore: store, fetchImpl, sleep, now: ticking(),
    });

    const attempt = await client.beginPairing();

    expect(await attempt.wait()).toBe("denied");
    expect(sleep.mock.calls.map((call) => call[0])).toEqual([5000, 10000]);
    expect(store.load()).toBeNull();
  });

  it("expirado devolve expired e erros transitórios não interrompem a espera", async () => {
    const fetchImpl = vi.fn()
      .mockResolvedValueOnce(started())
      .mockRejectedValueOnce(new TypeError("fetch failed"))
      .mockResolvedValueOnce(json(400, { code: "PAIRING_EXPIRED" }));
    const client = new ControleGastosApiClient({
      apiBaseUrl: "http://api.test", sessionStore: new MemorySessionStore(), fetchImpl,
      sleep: async () => undefined, now: ticking(),
    });

    expect(await (await client.beginPairing()).wait()).toBe("expired");
  });
});

describe("pnpm auth-pair", () => {
  let dir: string;
  let sessionPath: string;
  let printed: string;
  beforeEach(() => {
    dir = mkdtempSync(join(tmpdir(), "cg-pair-cli-"));
    sessionPath = join(dir, "sessao.json");
    printed = "";
  });
  afterEach(() => rmSync(dir, { recursive: true, force: true }));

  const run = (fetchImpl: typeof fetch) =>
    runPairCli({
      env: {
        CONTROLE_GASTOS_API_BASE_URL: "http://api.test",
        CONTROLE_GASTOS_WEB_BASE_URL: "http://web.test",
        CONTROLE_GASTOS_SESSION_PATH: sessionPath,
      },
      write: (text) => { printed += text; },
      fetchImpl, sleep: async () => undefined, now: ticking(),
    });

  it("aprovado: mostra código e link, salva a sessão 0600 e não imprime segredos", async () => {
    const code = await run(vi.fn().mockResolvedValueOnce(started()).mockResolvedValueOnce(approved()) as unknown as typeof fetch);

    expect(code).toBe(0);
    expect(printed).toContain("ABCD-2345");
    expect(printed).toContain("http://web.test/conta/agentes?codigo=ABCD-2345");
    for (const secret of [DEVICE_SECRET, ACCESS, REFRESH]) expect(printed).not.toContain(secret);
    expect(statSync(sessionPath).mode & 0o777).toBe(0o600);
    expect(JSON.parse(readFileSync(sessionPath, "utf8")).refreshToken).toBe(REFRESH);
  });

  it("recusado: encerra informando e não salva sessão", async () => {
    const code = await run(vi.fn().mockResolvedValueOnce(started()).mockResolvedValueOnce(json(400, { code: "ACCESS_DENIED" })) as unknown as typeof fetch);

    expect(code).toBe(1);
    expect(printed).toContain("recusado");
    expect(existsSync(sessionPath)).toBe(false);
  });

  it("expirado: pede para iniciar de novo e não salva sessão", async () => {
    const code = await run(vi.fn().mockResolvedValueOnce(started()).mockResolvedValueOnce(json(400, { code: "PAIRING_EXPIRED" })) as unknown as typeof fetch);

    expect(code).toBe(1);
    expect(printed).toContain("expirou");
    expect(existsSync(sessionPath)).toBe(false);
  });
});
