import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { createApiClient } from "./api";

function clientReturning(status: number, body: unknown) {
  const request = vi.fn().mockResolvedValue(
    new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } }),
  );
  return { api: createApiClient({ request } as unknown as AuthClient), request };
}

const line = {
  fingerprint: "a".repeat(64),
  occurredAt: "2026-12-05",
  amount: "1234.56",
  description: "Mercado",
  envelopeId: "e1",
};

describe("importação de extrato no cliente da API", () => {
  it("envia arquivo e tipo como multipart, sem fixar Content-Type", async () => {
    const preview = { lines: [{ ...line, status: "NEW", reason: null }] };
    const { api, request } = clientReturning(200, preview);
    const file = new File(["data;descrição;valor"], "extrato.csv", { type: "text/csv" });

    await expect(api.previewStatementImport(file, "STATEMENT")).resolves.toEqual(preview);

    const [url, init] = request.mock.calls[0];
    expect(url).toBe("/api/v1/imports/preview");
    expect(init.method).toBe("POST");
    expect(init.body).toBeInstanceOf(FormData);
    expect((init.body as FormData).get("source")).toBe("STATEMENT");
    expect(((init.body as FormData).get("file") as File).name).toBe("extrato.csv");
    expect(new Headers(init.headers).has("Content-Type")).toBe(false);
  });

  it("confirma as linhas com valor como string decimal", async () => {
    const { api, request } = clientReturning(200, { created: 1, skipped: 0 });

    await expect(api.confirmStatementImport([line])).resolves.toEqual({ created: 1, skipped: 0 });

    const [url, init] = request.mock.calls[0];
    expect(url).toBe("/api/v1/imports");
    expect(init.method).toBe("POST");
    expect(JSON.parse(init.body)).toEqual({ lines: [line] });
  });

  it("propaga o motivo da recusa do arquivo", async () => {
    const { api } = clientReturning(413, { title: "Arquivo grande demais", detail: "O limite é 512 KB", code: "IMPORT_TOO_LARGE" });

    await expect(api.previewStatementImport(new File(["x"], "a.ofx"), "CARD")).rejects.toMatchObject({
      status: 413,
      detail: "O limite é 512 KB",
    });
  });
});
