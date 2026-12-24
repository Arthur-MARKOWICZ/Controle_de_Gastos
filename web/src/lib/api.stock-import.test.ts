import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { createApiClient } from "./api";

const base = "/api/v1/investments/stocks/import";

function clientReturning(response: Response) {
  const request = vi.fn().mockResolvedValue(response);
  return { api: createApiClient({ request } as unknown as AuthClient), request };
}

const json = (status: number, body: unknown) =>
  new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });

const line = {
  ticker: "PETR4",
  quantity: 100,
  unitPrice: { amount: "38.47", currency: "BRL" as const },
  purchaseDate: "2026-09-03",
  assetType: "STOCK" as const,
};

const file = new File(["x"], "carteira.xlsx");

describe("importação da carteira no cliente da API", () => {
  it("baixa o modelo com o nome informado pela API", async () => {
    const { api, request } = clientReturning(
      new Response("PK", {
        status: 200,
        headers: { "Content-Disposition": 'attachment; filename="modelo-carteira.xlsx"' },
      }),
    );

    const { blob, filename } = await api.downloadStockImportTemplate();

    expect(filename).toBe("modelo-carteira.xlsx");
    expect(await blob.text()).toBe("PK");
    expect(request.mock.calls[0][0]).toBe(`${base}/template`);
  });

  it("falha do download vira erro da API", async () => {
    const { api } = clientReturning(json(401, { code: "UNAUTHENTICATED", title: "Não autenticado", detail: "Entre novamente" }));

    await expect(api.downloadStockImportTemplate()).rejects.toMatchObject({ status: 401 });
  });

  it("envia o arquivo como multipart, sem fixar Content-Type", async () => {
    const preview = { lines: [{ row: 2, status: "NEW", reason: null, ...line }] };
    const { api, request } = clientReturning(json(200, preview));

    await expect(api.previewStockImport(file)).resolves.toEqual(preview);

    const [url, init] = request.mock.calls[0];
    expect(url).toBe(`${base}/preview`);
    expect(init.method).toBe("POST");
    expect(((init.body as FormData).get("file") as File).name).toBe("carteira.xlsx");
    expect(new Headers(init.headers).has("Content-Type")).toBe(false);
  });

  it("confirma as linhas com dinheiro como string e o aceite de duplicado", async () => {
    const { api, request } = clientReturning(json(200, { created: 1, skipped: 0 }));
    const lines = [{ ...line, acceptDuplicate: true }];

    await expect(api.confirmStockImport(lines)).resolves.toEqual({ created: 1, skipped: 0 });

    const [url, init] = request.mock.calls[0];
    expect(url).toBe(base);
    expect(init.method).toBe("POST");
    expect(new Headers(init.headers).get("Content-Type")).toBe("application/json");
    expect(JSON.parse(init.body)).toEqual({ lines });
  });

  it("propaga o motivo da recusa do arquivo", async () => {
    const { api } = clientReturning(json(400, { code: "IMPORT_INVALID", title: "Arquivo inválido", detail: "Falta a coluna ticker" }));

    await expect(api.previewStockImport(file)).rejects.toMatchObject({
      status: 400,
      detail: "Falta a coluna ticker",
    });
  });
});
