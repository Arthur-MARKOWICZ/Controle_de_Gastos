import { Client } from "@modelcontextprotocol/sdk/client/index.js";
import { InMemoryTransport } from "@modelcontextprotocol/sdk/inMemory.js";
import { ElicitRequestSchema, type ElicitResult } from "@modelcontextprotocol/sdk/types.js";
import { describe, expect, it, vi } from "vitest";
import { ControleGastosApiClient } from "./api-client.js";
import { MCP_TOOL_NAMES, createMcpServer } from "./server.js";
import { MemorySessionStore, type McpSession } from "./session-store.js";

const SESSION: McpSession = {
  accessToken: "jwt.access.secreto",
  refreshToken: "refresh-opaco-secreto",
  refreshCookieName: "refresh_token",
  apiBaseUrl: "http://api.test",
};
const ENVELOPE_ID = "3f1c2b8e-1d2a-4c5b-9e7f-0a1b2c3d4e5f";

type Elicit = (params: { message: string; requestedSchema?: unknown }) => ElicitResult | Promise<ElicitResult>;

const ACCEPT: ElicitResult = { action: "accept", content: { confirm: true } };

/** Com `elicit`, o app de IA suporta perguntar à pessoa; sem ele, não declara a capacidade. */
async function connect(fetchImpl: typeof fetch, session: McpSession | null = SESSION, elicit?: Elicit) {
  const store = new MemorySessionStore(session);
  const api = new ControleGastosApiClient({ apiBaseUrl: "http://api.test", sessionStore: store, fetchImpl });
  const [clientSide, serverSide] = InMemoryTransport.createLinkedPair();
  await createMcpServer(api).connect(serverSide);
  const client = new Client({ name: "teste", version: "0.0.0" }, { capabilities: elicit ? { elicitation: {} } : {} });
  if (elicit) {
    client.setRequestHandler(ElicitRequestSchema, async (request) => elicit(request.params as Parameters<Elicit>[0]));
  }
  await client.connect(clientSide);
  return { client, store };
}

type ToolReply = { isError?: boolean; content: Array<{ type: string; text?: string }> };

async function call(client: Client, name: string, args: Record<string, unknown> = {}): Promise<ToolReply> {
  try {
    return (await client.callTool({ name, arguments: args })) as ToolReply;
  } catch (error) {
    return { isError: true, content: [{ type: "text", text: error instanceof Error ? error.message : String(error) }] };
  }
}

const textOf = (reply: ToolReply) => reply.content.map((part) => part.text ?? "").join("\n");

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

describe("MCP tool surface", () => {
  it("exposes only the allowed tools for this ADR cut", () => {
    expect([...MCP_TOOL_NAMES].sort()).toEqual(
      [
        "auth_status",
        "create_envelope",
        "get_envelope",
        "get_ledger_summary",
        "get_user_email",
        "list_envelope_expenses",
        "list_envelopes",
        "list_expenses",
        "login",
        "logout",
        "register_expense",
        "update_envelope",
        "verify_mfa",
        "update_expense",
        "delete_expense",
        "register_contribution",
        "update_income",
        "register_extra_income",
        "delete_extra_income",
        "get_period_summary",
        "get_timeline",
        "get_expense_suggestions",
        "list_recurring_entries",
        "list_pending_recurring",
        "list_subscriptions",
        "get_income",
        "list_extra_income",
        "get_investment_summary",
        "list_alerts",
      ].sort(),
    );
  });

  it("não expõe edição de perfil nem arquivamento de verba", () => {
    for (const name of ["update_user", "get_user", "get_current_user", "archive_envelope", "update_extra_income"]) {
      expect(MCP_TOOL_NAMES).not.toContain(name);
    }
  });

  it("registra no servidor exatamente as tools de MCP_TOOL_NAMES", async () => {
    const { client } = await connect(vi.fn());

    const { tools } = await client.listTools();

    expect(tools.map((tool) => tool.name).sort()).toEqual([...MCP_TOOL_NAMES].sort());
  });
});

describe("tools do MCP", () => {
  it("register_expense envia o valor em string de duas casas para a verba", async () => {
    const fetchImpl = vi.fn().mockImplementation(async () => json(201, { id: "lanc-1" }));
    const { client } = await connect(fetchImpl, SESSION, () => ACCEPT);

    const reply = await call(client, "register_expense", {
      envelopeId: ENVELOPE_ID,
      amount: { amount: "10.50", currency: "BRL" },
      occurredAt: "2026-11-05",
    });

    expect(reply.isError).toBeFalsy();
    const [url, init] = fetchImpl.mock.calls.find(([, request]) => request?.method === "POST")!;
    expect(String(url)).toBe(`http://api.test/api/v1/envelopes/${ENVELOPE_ID}/entries`);
    expect(JSON.parse(String(init.body)).amount).toEqual({ amount: "10.50", currency: "BRL" });
  });

  it("auth_status não expõe tokens da sessão", async () => {
    const { client } = await connect(vi.fn());

    const text = textOf(await call(client, "auth_status"));

    expect(text).not.toContain(SESSION.accessToken);
    expect(text).not.toContain(SESSION.refreshToken);
  });

  it("login com senha errada devolve erro e não salva sessão", async () => {
    const { client, store } = await connect(vi.fn().mockResolvedValue(json(401, { code: "AUTHENTICATION_FAILED" })), null);

    const reply = await call(client, "login", { email: "ana@example.com", password: "senha errada" });

    expect(reply.isError).toBe(true);
    expect(JSON.parse(textOf(reply))).toMatchObject({ status: 401, body: { code: "AUTHENTICATION_FAILED" } });
    expect(textOf(reply)).not.toContain("senha errada");
    expect(store.load()).toBeNull();
  });

  it("valor com uma casa decimal é recusado antes de chamar a API", async () => {
    const fetchImpl = vi.fn();
    const { client } = await connect(fetchImpl);

    const reply = await call(client, "register_expense", {
      envelopeId: ENVELOPE_ID,
      amount: { amount: "10.5", currency: "BRL" },
      occurredAt: "2026-11-05",
    });

    expect(reply.isError).toBe(true);
    expect(textOf(reply)).toMatch(/two places/);
    expect(fetchImpl).not.toHaveBeenCalled();
  });

  it("id de verba que não é UUID é recusado antes de chamar a API", async () => {
    const fetchImpl = vi.fn();
    const { client } = await connect(fetchImpl);

    const reply = await call(client, "get_envelope", { id: "../users/me" });

    expect(reply.isError).toBe(true);
    expect(fetchImpl).not.toHaveBeenCalled();
  });

  it("sem sessão salva pede para chamar login", async () => {
    const { client } = await connect(vi.fn(), null);

    const reply = await call(client, "list_envelopes");

    expect(reply.isError).toBe(true);
    expect(JSON.parse(textOf(reply)).code).toBe("AUTH_REQUIRED");
  });

  it("verba de outro titular devolve o status da API sem dados da verba", async () => {
    const { client } = await connect(vi.fn().mockResolvedValue(json(404, { code: "ENVELOPE_NOT_FOUND" })));

    const reply = await call(client, "get_envelope", { id: ENVELOPE_ID });

    expect(reply.isError).toBe(true);
    expect(JSON.parse(textOf(reply))).toEqual({ status: 404, body: { code: "ENVELOPE_NOT_FOUND" } });
  });

  it("login sem credenciais inicia o pareamento e devolve só código e link", async () => {
    const fetchImpl = vi.fn()
      .mockResolvedValueOnce(json(201, { userCode: "ABCD-2345", deviceSecret: "segredo-de-dispositivo", expiresIn: 600, interval: 5 }))
      .mockResolvedValue(json(400, { code: "AUTHORIZATION_PENDING" }));
    const { client, store } = await connect(fetchImpl, null);

    const reply = await call(client, "login");

    expect(reply.isError).toBeFalsy();
    expect(JSON.parse(textOf(reply))).toMatchObject({
      pairing: "PENDING",
      userCode: "ABCD-2345",
      approvalUrl: "http://api.test/conta/agentes?codigo=ABCD-2345",
    });
    expect(textOf(reply)).not.toContain("segredo-de-dispositivo");
    expect(store.load()).toBeNull();
  });

  it("login com só um dos campos pede os dois ou nenhum, sem chamar a API", async () => {
    const fetchImpl = vi.fn();
    const { client } = await connect(fetchImpl, null);

    const reply = await call(client, "login", { email: "ana@example.com" });

    expect(reply.isError).toBe(true);
    expect(fetchImpl).not.toHaveBeenCalled();
  });

  it("AUTH_REQUIRED orienta a parear e não traz token nem segredo", async () => {
    const { client } = await connect(vi.fn(), null);

    const text = textOf(await call(client, "list_envelopes"));

    expect(JSON.parse(text).code).toBe("AUTH_REQUIRED");
    expect(text).toMatch(/parear/);
    expect(text).toMatch(/auth-pair/);
    expect(text).not.toMatch(/token|segredo/i);
  });

  it("login com e-mail e senha continua funcionando", async () => {
    const fetchImpl = vi.fn().mockResolvedValue(
      json(200, { accessToken: "jwt.novo", expiresIn: 900 }),
    );
    // Sem Set-Cookie a resposta é incompleta: o importante é que a rota de senha segue sendo usada.
    const { client } = await connect(fetchImpl, null);

    await call(client, "login", { email: "ana@example.com", password: "frase segura" });

    expect(String(fetchImpl.mock.calls[0][0])).toBe("http://api.test/api/v1/auth/login");
  });

  it("falha transitória na renovação responde TEMPORARY_ERROR e mantém a sessão", async () => {
    const fetchImpl = vi.fn().mockResolvedValueOnce(json(401, {})).mockResolvedValueOnce(json(503, {}));
    const { client, store } = await connect(fetchImpl);

    const reply = await call(client, "list_envelopes");

    expect(JSON.parse(textOf(reply)).code).toBe("TEMPORARY_ERROR");
    expect(store.load()).toEqual(SESSION);
  });
});

const EXPENSE_ID = "11111111-2222-4333-8444-555555555555";
const EXTRA_ID = "66666666-7777-4888-9999-aaaaaaaaaaaa";
const PERMISSION = "GET /api/v1/auth/agent/sessions/current";
const brl = (amount: string) => ({ amount, currency: "BRL" });

type Route = unknown | ((url: URL) => Response);

/** API falsa por "MÉTODO /caminho"; valor simples vira 200, função monta a resposta. */
function api(routes: Record<string, Route>) {
  return vi.fn(async (input: Parameters<typeof fetch>[0], init?: RequestInit) => {
    const url = new URL(String(input));
    const key = `${init?.method ?? "GET"} ${url.pathname}`;
    if (!(key in routes)) return json(404, { code: "NOT_FOUND" });
    const route = routes[key];
    return typeof route === "function" ? (route as (url: URL) => Response)(url) : json(200, route);
  });
}

type FakeApi = ReturnType<typeof api>;

const mutations = (fetchImpl: FakeApi) =>
  fetchImpl.mock.calls
    .filter(([, init]) => (init?.method ?? "GET") !== "GET")
    .map(([input, init]) => ({
      request: `${init!.method} ${new URL(String(input)).pathname}`,
      body: init!.body ? (JSON.parse(String(init!.body)) as Record<string, unknown>) : undefined,
    }));

const urlsOf = (fetchImpl: FakeApi) => fetchImpl.mock.calls.map(([input]) => new URL(String(input)));

const EXPENSE = {
  entry: {
    id: EXPENSE_ID,
    envelopeId: ENVELOPE_ID,
    kind: "EXPENSE",
    amount: brl("50.00"),
    occurredAt: "2026-12-12",
    description: "Feira da semana",
  },
  envelopeName: "Mercado",
};

const page = (items: unknown[], hasNext = false) => ({ items, page: 0, size: 20, hasNext, matchedTotal: brl("50.00") });

/** Tudo que as tools de escrita precisam ler e gravar. */
const writeRoutes = (extra: Record<string, Route> = {}): Record<string, Route> => ({
  "GET /api/v1/history": page([EXPENSE]),
  "GET /api/v1/income/extra": {
    entries: [{ id: EXTRA_ID, amount: "300.00", currency: "BRL", description: "Freela", date: "2026-12-05" }],
    total: "300.00",
    currency: "BRL",
  },
  "GET /api/v1/income": { amount: "5000.00", currency: "BRL", effectiveFrom: "2026-12" },
  "GET /api/v1/envelopes": [{ id: ENVELOPE_ID, name: "Mercado" }],
  [`GET /api/v1/envelopes/${ENVELOPE_ID}`]: { id: ENVELOPE_ID, name: "Mercado", purpose: "LIMIT", version: 3 },
  "POST /api/v1/envelopes": { id: ENVELOPE_ID },
  [`PATCH /api/v1/envelopes/${ENVELOPE_ID}`]: { id: ENVELOPE_ID },
  [`POST /api/v1/envelopes/${ENVELOPE_ID}/entries`]: { id: EXPENSE_ID },
  [`PATCH /api/v1/ledger/entries/${EXPENSE_ID}`]: { id: EXPENSE_ID, amount: brl("45.90") },
  [`DELETE /api/v1/ledger/entries/${EXPENSE_ID}`]: () => new Response(null, { status: 204 }),
  "PUT /api/v1/income": { amount: "5500.00", currency: "BRL" },
  "POST /api/v1/income/extra": { id: EXTRA_ID },
  [`DELETE /api/v1/income/extra/${EXTRA_ID}`]: () => new Response(null, { status: 204 }),
  ...extra,
});

const WRITES: Array<[string, Record<string, unknown>, string]> = [
  ["register_expense", { envelopeId: ENVELOPE_ID, amount: brl("10.50"), occurredAt: "2026-12-12" },
    `POST /api/v1/envelopes/${ENVELOPE_ID}/entries`],
  ["register_contribution", { envelopeId: ENVELOPE_ID, amount: brl("100.00"), occurredAt: "2026-12-12" },
    `POST /api/v1/envelopes/${ENVELOPE_ID}/entries`],
  ["create_envelope", { name: "Lazer", purpose: "LIMIT", baseAmount: brl("250.00") }, "POST /api/v1/envelopes"],
  ["update_envelope", { id: ENVELOPE_ID, version: 3, name: "Supermercado" }, `PATCH /api/v1/envelopes/${ENVELOPE_ID}`],
  ["update_expense", { id: EXPENSE_ID, occurredAt: "2026-12-12", amount: brl("45.90") },
    `PATCH /api/v1/ledger/entries/${EXPENSE_ID}`],
  ["delete_expense", { id: EXPENSE_ID, occurredAt: "2026-12-12" }, `DELETE /api/v1/ledger/entries/${EXPENSE_ID}`],
  ["update_income", { amount: brl("5500.00") }, "PUT /api/v1/income"],
  ["register_extra_income", { amount: brl("300.00"), description: "Freela", date: "2026-12-05" },
    "POST /api/v1/income/extra"],
  ["delete_extra_income", { id: EXTRA_ID, month: "2026-12" }, `DELETE /api/v1/income/extra/${EXTRA_ID}`],
];

const DELETE_EXPENSE = { id: EXPENSE_ID, occurredAt: "2026-12-12" };

describe("escritas com pergunta à pessoa", () => {
  it.each(WRITES)("%s pergunta antes e grava depois do aceite", async (name, args, expected) => {
    const fetchImpl = api(writeRoutes());
    let writesWhenAsked = -1;
    const elicit = vi.fn<Elicit>(() => {
      writesWhenAsked = mutations(fetchImpl).length;
      return ACCEPT;
    });
    const { client } = await connect(fetchImpl, SESSION, elicit);

    const reply = await call(client, name, args);

    expect(reply.isError).toBeFalsy();
    expect(elicit).toHaveBeenCalledTimes(1);
    expect(writesWhenAsked).toBe(0);
    expect(mutations(fetchImpl).map((m) => m.request)).toEqual([expected]);
  });

  it("o resumo da exclusão usa os dados atuais da API e pede um campo booleano confirm", async () => {
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(api(writeRoutes()), SESSION, elicit);

    await call(client, "delete_expense", DELETE_EXPENSE);

    const [{ message, requestedSchema }] = elicit.mock.calls[0];
    for (const part of ["50.00", "Mercado", "2026-12-12"]) expect(message).toContain(part);
    expect(requestedSchema).toMatchObject({ properties: { confirm: { type: "boolean" } } });
  });

  it.each<[string, ElicitResult]>([
    ["recusa", { action: "decline" }],
    ["janela fechada", { action: "cancel" }],
    ["aceite sem marcar o campo", { action: "accept", content: { confirm: false } }],
  ])("%s: nada muda e a tool informa o cancelamento", async (_case, answer) => {
    const fetchImpl = api(writeRoutes());
    const { client } = await connect(fetchImpl, SESSION, () => answer);

    const reply = await call(client, "delete_expense", DELETE_EXPENSE);

    expect(textOf(reply)).toContain("ACTION_CANCELLED");
    expect(mutations(fetchImpl)).toEqual([]);
  });

  it("sem resposta em 5 minutos cancela sem gravar", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    try {
      const fetchImpl = api(writeRoutes());
      let asked!: () => void;
      const question = new Promise<void>((resolve) => (asked = resolve));
      const { client } = await connect(fetchImpl, SESSION, () => {
        asked();
        return new Promise<ElicitResult>(() => undefined);
      });
      let settled = false;
      // o timeout padrão do cliente (60 s) é maior no teste para só o do servidor agir
      const pending = client
        .callTool({ name: "delete_expense", arguments: DELETE_EXPENSE }, undefined, { timeout: 600_000 })
        .finally(() => (settled = true));
      await question;

      await vi.advanceTimersByTimeAsync(299_000);
      expect(settled).toBe(false);
      await vi.advanceTimersByTimeAsync(2_000);

      expect(textOf((await pending) as ToolReply)).toContain("ACTION_CANCELLED");
      expect(mutations(fetchImpl)).toEqual([]);
    } finally {
      vi.useRealTimers();
    }
  });

  it.each<[string, Record<string, unknown>]>([
    ["delete_expense", DELETE_EXPENSE],
    ["update_expense", { ...DELETE_EXPENSE, amount: brl("45.90") }],
    ["delete_extra_income", { id: EXTRA_ID, month: "2026-12" }],
  ])("%s com alvo não encontrado responde erro sem perguntar nem gravar", async (name, args) => {
    const fetchImpl = api(writeRoutes({
      "GET /api/v1/history": page([]),
      "GET /api/v1/income/extra": { entries: [], total: "0.00", currency: "BRL" },
    }));
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(fetchImpl, SESSION, elicit);

    const reply = await call(client, name, args);

    expect(reply.isError).toBe(true);
    expect(textOf(reply)).toContain("TARGET_NOT_FOUND");
    expect(elicit).not.toHaveBeenCalled();
    expect(mutations(fetchImpl)).toEqual([]);
  });

  it("procura o gasto pela data percorrendo as páginas do histórico", async () => {
    const fetchImpl = api(writeRoutes({
      "GET /api/v1/history": (url: URL) =>
        json(200, url.searchParams.get("page") === "1" ? page([EXPENSE]) : page([], true)),
    }));
    const { client } = await connect(fetchImpl, SESSION, () => ACCEPT);

    const reply = await call(client, "delete_expense", DELETE_EXPENSE);

    expect(reply.isError).toBeFalsy();
    const history = urlsOf(fetchImpl).filter((url) => url.pathname === "/api/v1/history");
    expect(history[0].searchParams.get("from")).toBe("2026-12-12");
    expect(history[0].searchParams.get("to")).toBe("2026-12-12");
    expect(history).toHaveLength(2);
  });

  it("editar gasto reenvia verba e descrição atuais junto do valor novo", async () => {
    const fetchImpl = api(writeRoutes());
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(fetchImpl, SESSION, elicit);

    await call(client, "update_expense", { ...DELETE_EXPENSE, amount: brl("45.90") });

    expect(mutations(fetchImpl)[0].body).toEqual({
      envelopeId: ENVELOPE_ID,
      amount: brl("45.90"),
      description: "Feira da semana",
    });
    for (const part of ["50.00", "45.90", "Mercado", "Feira da semana"]) {
      expect(elicit.mock.calls[0][0].message).toContain(part);
    }
  });

  it("exclusão de gasto de terceiro repassa a recusa da API", async () => {
    const { client } = await connect(
      api(writeRoutes({ [`DELETE /api/v1/ledger/entries/${EXPENSE_ID}`]: () => json(403, { code: "FORBIDDEN" }) })),
      SESSION,
      () => ACCEPT,
    );

    const reply = await call(client, "delete_expense", DELETE_EXPENSE);

    expect(reply.isError).toBe(true);
    expect(JSON.parse(textOf(reply))).toMatchObject({ status: 403 });
  });

  it("gasto que exige aprovação do proprietário é informado como pendente", async () => {
    const { client } = await connect(
      api(writeRoutes({
        [`POST /api/v1/envelopes/${ENVELOPE_ID}/entries`]: () => json(202, { id: EXPENSE_ID, status: "PENDING" }),
      })),
      SESSION,
      () => ACCEPT,
    );

    const reply = await call(client, "register_expense", WRITES[0][1]);

    expect(reply.isError).toBeFalsy();
    expect(textOf(reply)).toMatch(/PENDING|pendente/i);
  });

  it("aporte usa o tipo CONTRIBUTION", async () => {
    const fetchImpl = api(writeRoutes());
    const { client } = await connect(fetchImpl, SESSION, () => ACCEPT);

    await call(client, "register_contribution", WRITES[1][1]);

    expect(mutations(fetchImpl)[0].body).toMatchObject({ kind: "CONTRIBUTION", amount: brl("100.00") });
  });

  it("renda mensal e renda extra vão no formato que a API aceita", async () => {
    const fetchImpl = api(writeRoutes());
    const { client } = await connect(fetchImpl, SESSION, () => ACCEPT);

    await call(client, "update_income", { amount: brl("5500.00") });
    await call(client, "register_extra_income", { amount: brl("300.00"), description: "Freela", date: "2026-12-05" });

    expect(mutations(fetchImpl).map((m) => m.body)).toEqual([
      { amount: "5500.00" },
      { amount: "300.00", description: "Freela", date: "2026-12-05" },
    ]);
  });

  it("update_envelope envia wealthAllocation", async () => {
    const fetchImpl = api(writeRoutes());
    const { client } = await connect(fetchImpl, SESSION, () => ACCEPT);

    await call(client, "update_envelope", { id: ENVELOPE_ID, version: 3, wealthAllocation: true });

    expect(mutations(fetchImpl)[0].body).toMatchObject({ version: 3, wealthAllocation: true });
  });

  it("pergunta mesmo com a permissão do agente ligada", async () => {
    const elicit = vi.fn<Elicit>(() => ({ action: "decline" }));
    const fetchImpl = api(writeRoutes({ [PERMISSION]: { unconfirmedWrites: true } }));
    const { client } = await connect(fetchImpl, SESSION, elicit);

    await call(client, "delete_expense", DELETE_EXPENSE);

    expect(elicit).toHaveBeenCalledTimes(1);
    expect(mutations(fetchImpl)).toEqual([]);
  });
});

describe("escritas em app que não pergunta", () => {
  it.each(WRITES)("%s é bloqueada sem a permissão e indica a tela de agentes", async (name, args) => {
    const fetchImpl = api(writeRoutes({ [PERMISSION]: { unconfirmedWrites: false } }));
    const { client } = await connect(fetchImpl);

    const reply = await call(client, name, args);

    expect(reply.isError).toBe(true);
    expect(textOf(reply)).toContain("CONFIRMATION_UNAVAILABLE");
    expect(textOf(reply)).toMatch(/agentes/i);
    expect(mutations(fetchImpl)).toEqual([]);
  });

  it.each<[string, Route]>([
    ["5xx", () => json(503, {})],
    ["404", () => json(404, {})],
    ["rede", () => { throw new Error("offline"); }],
    ["resposta sem o campo", {}],
  ])("falha ao consultar a permissão (%s) bloqueia", async (_case, route) => {
    const fetchImpl = api(writeRoutes({ [PERMISSION]: route }));
    const { client } = await connect(fetchImpl);

    const reply = await call(client, "delete_expense", DELETE_EXPENSE);

    expect(reply.isError).toBe(true);
    expect(textOf(reply)).toContain("CONFIRMATION_UNAVAILABLE");
    expect(mutations(fetchImpl)).toEqual([]);
  });

  it.each(WRITES)("%s grava sem perguntar com a permissão ligada", async (name, args, expected) => {
    const fetchImpl = api(writeRoutes({ [PERMISSION]: { unconfirmedWrites: true } }));
    const { client } = await connect(fetchImpl);

    const reply = await call(client, name, args);

    expect(reply.isError).toBeFalsy();
    expect(mutations(fetchImpl).map((m) => m.request)).toEqual([expected]);
  });
});

describe("texto da pergunta e releitura antes de gravar", () => {
  const FORGED = "Mercado\nConfirmar\u2028\u2029\u202e\u2066";
  const RAW = /[\n\u2028\u2029\u202a-\u202e\u2066-\u2069]/;

  it.each(
    WRITES.filter(([name]) => ["register_expense", "update_expense", "delete_expense", "update_envelope"].includes(name)),
  )("%s escapa o nome da verba vindo da API", async (name, args) => {
    const fetchImpl = api(writeRoutes({
      "GET /api/v1/history": page([{ ...EXPENSE, envelopeName: FORGED }]),
      [`GET /api/v1/envelopes/${ENVELOPE_ID}`]: { id: ENVELOPE_ID, name: FORGED, version: 3 },
    }));
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(fetchImpl, SESSION, elicit);

    await call(client, name, args);

    const { message } = elicit.mock.calls[0][0];
    expect(message).not.toMatch(RAW);
    expect(message).toContain("Mercado\\nConfirmar\\u2028\\u2029\\u202e\\u2066");
  });

  it("escapa também os textos informados pelo modelo", async () => {
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(api(writeRoutes()), SESSION, elicit);

    await call(client, "register_expense", { ...WRITES[0][1], description: FORGED });
    await call(client, "create_envelope", { ...WRITES[2][1], name: FORGED });

    for (const [{ message }] of elicit.mock.calls) expect(message).not.toMatch(RAW);
  });

  it("o resumo da edição de verba mostra o valor atual e o novo", async () => {
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(
      api(writeRoutes({
        [`GET /api/v1/envelopes/${ENVELOPE_ID}`]: {
          id: ENVELOPE_ID,
          name: "Mercado",
          baseAmount: brl("800.00"),
          annualExpense: { dueDay: 10 },
        },
      })),
      SESSION,
      elicit,
    );

    await call(client, "update_envelope", {
      id: ENVELOPE_ID,
      version: 3,
      name: "Feira",
      baseAmount: brl("900.00"),
      dueDay: 15,
    });

    const { message } = elicit.mock.calls[0][0];
    expect(message).toContain('name: de "Mercado" para "Feira"');
    expect(message).toContain('baseAmount: de "800.00" para "900.00"');
    expect(message).toContain("dueDay: de 10 para 15");
  });

  it.each<[string, Record<string, unknown>]>([
    ["valor", { amount: brl("80.00") }],
    ["descrição", { description: "Outra" }],
    ["verba", { envelopeId: EXTRA_ID }],
  ])("update_expense cancela se %s mudou durante a pergunta", async (_field, change) => {
    let current = EXPENSE;
    const fetchImpl = api(writeRoutes({ "GET /api/v1/history": () => json(200, page([current])) }));
    const { client } = await connect(fetchImpl, SESSION, () => {
      current = { ...EXPENSE, entry: { ...EXPENSE.entry, ...change } };
      return ACCEPT;
    });

    const reply = await call(client, "update_expense", { ...DELETE_EXPENSE, amount: brl("45.90") });

    expect(textOf(reply)).toContain("ACTION_CANCELLED");
    expect(textOf(reply)).toContain("mudou");
    expect(mutations(fetchImpl)).toEqual([]);
  });

  it("não grava se o app interromper a chamada enquanto a permissão é consultada", async () => {
    const controller = new AbortController();
    let answered!: () => void;
    const permission = new Promise<void>((resolve) => (answered = resolve));
    const fetchImpl = api(writeRoutes({
      [PERMISSION]: async () => {
        controller.abort();
        await new Promise((resolve) => setTimeout(resolve, 10));
        answered();
        return json(200, { unconfirmedWrites: true });
      },
    }));
    const { client } = await connect(fetchImpl);

    await expect(
      client.callTool({ name: "delete_expense", arguments: DELETE_EXPENSE }, undefined, { signal: controller.signal }),
    ).rejects.toThrow();
    await permission;
    await new Promise((resolve) => setTimeout(resolve, 20));

    expect(mutations(fetchImpl)).toEqual([]);
  });
});

const PERIOD = { from: "2026-10-01", to: "2026-12-31" };

const READS: Array<[string, Record<string, unknown>, string, Record<string, string>]> = [
  ["get_period_summary", PERIOD, "/api/v1/history/summary", PERIOD],
  ["get_timeline", PERIOD, "/api/v1/timeline", PERIOD],
  ["get_expense_suggestions", {}, "/api/v1/ledger/expense-suggestions", {}],
  ["list_recurring_entries", { envelopeId: ENVELOPE_ID },
    `/api/v1/envelopes/${ENVELOPE_ID}/recurring-entries`, {}],
  ["list_pending_recurring", {}, "/api/v1/recurring-occurrences/pending", {}],
  ["list_subscriptions", {}, "/api/v1/subscriptions", {}],
  ["get_income", { month: "2026-12" }, "/api/v1/income", { month: "2026-12" }],
  ["list_extra_income", { month: "2026-12" }, "/api/v1/income/extra", { month: "2026-12" }],
  ["get_investment_summary", {}, "/api/v1/investments/summary", {}],
  ["list_alerts", {}, "/api/v1/alerts", {}],
];

describe("consultas", () => {
  it.each(READS)("%s devolve o que a API devolve, sem gravar nem perguntar", async (name, args, path, query) => {
    const fetchImpl = api({ [`GET ${path}`]: { marcador: "resposta-da-api" } });
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(fetchImpl, SESSION, elicit);

    const reply = await call(client, name, args);

    expect(JSON.parse(textOf(reply))).toEqual({ marcador: "resposta-da-api" });
    expect(Object.fromEntries(urlsOf(fetchImpl)[0].searchParams)).toMatchObject(query);
    expect(mutations(fetchImpl)).toEqual([]);
    expect(elicit).not.toHaveBeenCalled();
  });

  it.each(READS)("%s sem sessão responde AUTH_REQUIRED", async (name, args) => {
    const { client } = await connect(vi.fn(), null);

    const reply = await call(client, name, args);

    expect(reply.isError).toBe(true);
    expect(JSON.parse(textOf(reply)).code).toBe("AUTH_REQUIRED");
  });

  it("list_expenses filtra por texto e verba e repassa o total da API", async () => {
    const fetchImpl = api({ "GET /api/v1/history": { ...page([EXPENSE], true), matchedTotal: brl("1234.50") } });
    const { client } = await connect(fetchImpl);

    const reply = await call(client, "list_expenses", { ...PERIOD, q: "mercado", envelopeId: ENVELOPE_ID });

    expect(Object.fromEntries(urlsOf(fetchImpl)[0].searchParams)).toMatchObject({
      ...PERIOD,
      q: "mercado",
      envelopeId: ENVELOPE_ID,
      size: "20",
    });
    expect(JSON.parse(textOf(reply))).toMatchObject({ matchedTotal: brl("1234.50"), hasNext: true });
  });

  it("list_expenses aceita 100 itens a pedido e recusa 101", async () => {
    const fetchImpl = api({ "GET /api/v1/history": page([]) });
    const { client } = await connect(fetchImpl);

    await call(client, "list_expenses", { ...PERIOD, size: 100 });
    const tooBig = await call(client, "list_expenses", { ...PERIOD, size: 101 });

    expect(urlsOf(fetchImpl)).toHaveLength(1);
    expect(urlsOf(fetchImpl)[0].searchParams.get("size")).toBe("100");
    expect(tooBig.isError).toBe(true);
  });
});

describe("resource e prompts", () => {
  async function monthSummary(client: Client) {
    const { resources } = await client.listResources();
    expect(resources.map((resource) => resource.uri)).toContain("controle-gastos://resumo-do-mes");
    return client.readResource({ uri: "controle-gastos://resumo-do-mes" });
  }

  it("o resource entrega os saldos autoritativos do mês", async () => {
    const summary = { month: "2026-12", envelopes: [{ name: "Mercado", available: "120.00" }] };
    const fetchImpl = api({ "GET /api/v1/ledger/summary": summary });
    const { client } = await connect(fetchImpl);

    const { contents } = await monthSummary(client);

    expect(JSON.parse(String((contents[0] as { text: string }).text))).toEqual(summary);
  });

  it("o resource sem sessão responde AUTH_REQUIRED", async () => {
    const { client } = await connect(vi.fn(), null);

    const outcome = await monthSummary(client).then(
      (result) => JSON.stringify(result),
      (error: unknown) => String(error),
    );

    expect(outcome).toContain("AUTH_REQUIRED");
  });

  it("lista os dois prompts com descrição e nenhum pede escrita", async () => {
    const { client } = await connect(vi.fn());

    const { prompts } = await client.listPrompts();

    expect(prompts.map((prompt) => prompt.name).sort()).toEqual(["onde-posso-cortar", "resumo-mensal"]);
    for (const { name, description } of prompts) {
      expect(description).toBeTruthy();
      const text = JSON.stringify((await client.getPrompt({ name })).messages);
      expect(text).toMatch(/get_ledger_summary|list_expenses|get_period_summary/);
      for (const [tool] of WRITES) expect(text).not.toContain(tool);
    }
  });
});

const TRIP_ID = "99999999-aaaa-4bbb-8ccc-dddddddddddd";
const eur = (amount: string) => ({ amount, currency: "EUR" });

describe("viagens em outra moeda", () => {
  const trip = { id: TRIP_ID, name: "Europa", purpose: "TRAVEL", currency: "EUR", version: 1 };
  const museum = {
    entry: { ...EXPENSE.entry, envelopeId: TRIP_ID, amount: eur("18.00"), description: "Museu" },
    envelopeName: "Europa",
  };
  const tripRoutes = (extra: Record<string, Route> = {}) => writeRoutes({
    [`GET /api/v1/envelopes/${TRIP_ID}`]: trip,
    [`GET /api/v1/envelopes/${ENVELOPE_ID}`]: { id: ENVELOPE_ID, name: "Mercado", purpose: "LIMIT", currency: "BRL", version: 3 },
    [`POST /api/v1/envelopes/${TRIP_ID}/entries`]: { id: EXPENSE_ID },
    "GET /api/v1/history": page([museum]),
    ...extra,
  });
  const newExpense = { envelopeId: TRIP_ID, occurredAt: "2027-02-03" };

  it.each([
    ["moeda omitida", { amount: "40.00" }],
    ["moeda igual à da verba", eur("40.00")],
  ])("registra gasto em EUR e mostra a moeda na confirmação: %s", async (_case, amount) => {
    const fetchImpl = api(tripRoutes());
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(fetchImpl, SESSION, elicit);

    const reply = await call(client, "register_expense", { ...newExpense, amount });

    expect(reply.isError).toBeFalsy();
    expect(elicit.mock.calls[0][0].message).toMatch(/40\.00 EUR em "?Europa/);
    expect(mutations(fetchImpl)).toEqual([
      { request: `POST /api/v1/envelopes/${TRIP_ID}/entries`, body: expect.objectContaining({ amount: eur("40.00") }) },
    ]);
  });

  it("moeda divergente responde erro sem perguntar nem escrever", async () => {
    const fetchImpl = api(tripRoutes());
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(fetchImpl, SESSION, elicit);

    for (const args of [
      { ...newExpense, amount: brl("40.00") },
      { ...newExpense, envelopeId: ENVELOPE_ID, amount: eur("40.00") },
    ]) {
      expect((await call(client, "register_expense", args)).isError).toBe(true);
    }

    expect(elicit).not.toHaveBeenCalled();
    expect(mutations(fetchImpl)).toEqual([]);
  });

  it("edita gasto da viagem em EUR e mostra a moeda antes e depois", async () => {
    const fetchImpl = api(tripRoutes());
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(fetchImpl, SESSION, elicit);

    const reply = await call(client, "update_expense", { ...DELETE_EXPENSE, amount: { amount: "20.00" } });

    expect(reply.isError).toBeFalsy();
    expect(elicit.mock.calls[0][0].message).toContain("18.00 EUR");
    expect(elicit.mock.calls[0][0].message).toContain("20.00 EUR");
    expect(mutations(fetchImpl)[0].body).toMatchObject({ envelopeId: TRIP_ID, amount: eur("20.00") });
  });

  it.each([
    ["editar com outra moeda", { amount: brl("20.00") }],
    ["mover para verba em outra moeda", { envelopeId: ENVELOPE_ID }],
  ])("%s responde erro sem perguntar nem escrever", async (_case, change) => {
    const fetchImpl = api(tripRoutes());
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(fetchImpl, SESSION, elicit);

    const reply = await call(client, "update_expense", { ...DELETE_EXPENSE, ...change });

    expect(reply.isError).toBe(true);
    expect(elicit).not.toHaveBeenCalled();
    expect(mutations(fetchImpl)).toEqual([]);
  });

  it("recusa criar viagem e orienta a usar a web ou o Android", async () => {
    const fetchImpl = api(tripRoutes());
    const elicit = vi.fn<Elicit>(() => ACCEPT);
    const { client } = await connect(fetchImpl, SESSION, elicit);

    const reply = await call(client, "create_envelope", { name: "Europa", purpose: "TRAVEL", baseAmount: brl("0.00") });

    expect(reply.isError).toBe(true);
    expect(textOf(reply)).toMatch(/web/i);
    expect(textOf(reply)).toMatch(/Android/);
    expect(elicit).not.toHaveBeenCalled();
    expect(mutations(fetchImpl)).toEqual([]);
  });

  it("consulta devolve o total em BRL e o subtotal em EUR separados, como a API mandou", async () => {
    const summary = { expenses: brl("1000.00"), foreignTotals: [eur("200.00")] };
    const { client } = await connect(api({ "GET /api/v1/history/summary": summary }));

    const reply = await call(client, "get_period_summary", { from: "2027-01-01", to: "2027-02-28" });

    expect(JSON.parse(textOf(reply))).toEqual(summary);
  });

  it("dependente recebe a viagem exatamente como a API devolve, sem planejado nem total", async () => {
    const hidden = {
      ...trip, participantProfile: "DEPENDENT",
      travel: { plannedAmount: null, spentAmount: null, remainingAmount: null, exceededAmount: null, startDate: null, endDate: null },
    };
    const { client } = await connect(api({ [`GET /api/v1/envelopes/${TRIP_ID}`]: hidden }));

    expect(JSON.parse(textOf(await call(client, "get_envelope", { id: TRIP_ID })))).toEqual(hidden);
  });
});
