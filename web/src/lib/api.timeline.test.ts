import { describe, expect, it, vi } from "vitest";
import type { AuthClient } from "../auth/auth-client";
import { createApiClient } from "./api";

function clientReturning(body: unknown) {
  const request = vi
    .fn()
    .mockResolvedValue(new Response(JSON.stringify(body), { status: 200, headers: { "Content-Type": "application/json" } }));
  return { api: createApiClient({ request } as unknown as AuthClient), request };
}

describe("API da linha do tempo", () => {
  it("consulta só from e to na primeira página", async () => {
    const { api, request } = clientReturning({ items: [], nextCursor: null });

    await expect(api.getTimeline("2026-12-01", "2026-12-09")).resolves.toEqual({ items: [], nextCursor: null });

    const url = new URL(request.mock.calls[0][0], "http://x");
    expect(url.pathname).toBe("/api/v1/timeline");
    expect([...url.searchParams.keys()].sort()).toEqual(["from", "to"]);
    expect(url.searchParams.get("from")).toBe("2026-12-01");
  });

  it("envia cursor e size quando informados", async () => {
    const { api, request } = clientReturning({ items: [], nextCursor: null });

    await api.getTimeline("2026-12-01", "2026-12-09", { cursor: "abc", size: 20 });

    const url = new URL(request.mock.calls[0][0], "http://x");
    expect(url.searchParams.get("cursor")).toBe("abc");
    expect(url.searchParams.get("size")).toBe("20");
    for (const key of ["page", "types", "q", "author"]) expect(url.searchParams.has(key)).toBe(false);
  });

  it("envia types e q quando informados e omite quando vazios", async () => {
    const { api, request } = clientReturning({ items: [], nextCursor: null });

    await api.getTimeline("2026-12-01", "2026-12-09", { types: ["EXPENSE", "INCOME"], q: "uber" });
    const second = clientReturning({ items: [], nextCursor: null });
    await second.api.getTimeline("2026-12-01", "2026-12-09", { types: [], q: "" });

    const full = new URL(request.mock.calls[0][0], "http://x");
    expect(full.searchParams.get("types")).toBe("EXPENSE,INCOME");
    expect(full.searchParams.get("q")).toBe("uber");
    const empty = new URL(second.request.mock.calls[0][0], "http://x");
    expect(empty.searchParams.has("types")).toBe(false);
    expect(empty.searchParams.has("q")).toBe(false);
  });

  it("devolve totals da primeira página e null nas seguintes", async () => {
    const totals = {
      income: { amount: "5200.00", currency: "BRL" },
      expenses: { amount: "1842.30", currency: "BRL" },
      balance: { amount: "3357.70", currency: "BRL" },
    };
    const first = clientReturning({ items: [], nextCursor: "c", totals });
    const next = clientReturning({ items: [], nextCursor: null, totals: null });

    const page = await first.api.getTimeline("2026-12-01", "2026-12-09");
    expect(page.totals?.balance.amount).toBe("3357.70");
    await expect(next.api.getTimeline("2026-12-01", "2026-12-09", { cursor: "c" })).resolves.toMatchObject({ totals: null });
  });
});
