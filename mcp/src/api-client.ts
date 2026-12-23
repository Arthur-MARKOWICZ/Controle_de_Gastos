import { parseRefreshCookie, readSetCookieHeaders } from "./cookies.js";
import type { components } from "./generated/api.js";
import type { McpSession, SessionStore } from "./session-store.js";

// Tipos derivados do contrato (ADR-0037): `pnpm gen:api` regenera a partir de docs/api/openapi.yaml.
type Schemas = components["schemas"];

export type Money = Schemas["MoneyDTO"];
export type EnvelopePurpose = Schemas["CreateEnvelopeBody"]["purpose"];
export type FundingMode = NonNullable<Schemas["CreateEnvelopeBody"]["fundingMode"]>;
export type CreateEnvelopeInput = Schemas["CreateEnvelopeBody"];
export type UpdateEnvelopeInput = Schemas["UpdateEnvelopeBody"];

/** Item de `/history`, no que as confirmações de edição e exclusão leem. */
export type HistoryExpense = {
  entry: { id: string; envelopeId: string; amount: Money; occurredAt: string; description?: string | null };
  envelopeName: string;
};

export type ExtraIncome = { id: string; amount: string; description: string; date: string };

export type RegisterEntryInput = {
  amount: Money;
  occurredAt: string;
  description?: string | null;
};

export type LoginSuccess = {
  authenticated: true;
  expiresIn: number;
};

export type LoginMfaChallenge = {
  mfaRequired: true;
  challengeId: string;
  expiresIn: number;
};

export type LoginResult = LoginSuccess | LoginMfaChallenge;

export type ApiClientOptions = {
  apiBaseUrl: string;
  sessionStore: SessionStore;
  fetchImpl?: typeof fetch;
  /** Origem da tela web de aprovação; padrão = origem da API (mesmo domínio, ADR-012). */
  webBaseUrl?: string;
  /** Rótulo mostrado ao titular na aprovação do pareamento. */
  agentLabel?: string;
  sleep?: (ms: number) => Promise<void>;
  now?: () => number;
};

export type PairingOutcome = "approved" | "denied" | "expired";

/** Pedido de pareamento em curso; o segredo de dispositivo fica só no fechamento de `wait`. */
export type PairingAttempt = {
  userCode: string;
  approvalUrl: string;
  expiresIn: number;
  wait(): Promise<PairingOutcome>;
};

const DEFAULT_AGENT_LABEL = "Agente MCP";
const DEFAULT_ACCESS_EXPIRES_IN = 900;

function errorCode(body: string): string | undefined {
  try {
    const parsed = JSON.parse(body) as { code?: unknown };
    return typeof parsed.code === "string" ? parsed.code : undefined;
  } catch {
    return undefined;
  }
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly body: string,
  ) {
    super(`API request failed with status ${status}`);
    this.name = "ApiError";
  }
}

export class AuthRequiredError extends Error {
  constructor(
    message = "Sessão ausente ou expirada. Chame a tool login de novo.",
  ) {
    super(message);
    this.name = "AuthRequiredError";
  }
}

/** Falha transitória (rede ou 5xx): a sessão local foi mantida e vale tentar de novo. */
export class TemporaryApiError extends Error {
  constructor(message = "Falha temporária ao falar com a API. A sessão foi mantida; tente de novo.") {
    super(message);
    this.name = "TemporaryApiError";
  }
}

/**
 * Cliente HTTP mínimo da API /api/v1.
 * Sessão estilo mobile: access + refresh local; refresh em 401.
 * Não registra tokens, cookies, senhas nem corpos.
 */
export class ControleGastosApiClient {
  private readonly apiBaseUrl: string;
  private readonly sessionStore: SessionStore;
  private readonly fetchImpl: typeof fetch;
  private readonly webBaseUrl: string;
  private readonly agentLabel: string;
  private readonly sleep: (ms: number) => Promise<void>;
  private readonly now: () => number;
  private refreshInFlight: Promise<void> | null = null;

  constructor(options: ApiClientOptions) {
    this.apiBaseUrl = options.apiBaseUrl.replace(/\/+$/, "");
    this.sessionStore = options.sessionStore;
    this.fetchImpl = options.fetchImpl ?? fetch;
    this.webBaseUrl = (options.webBaseUrl ?? this.apiBaseUrl).replace(/\/+$/, "");
    this.agentLabel = options.agentLabel ?? DEFAULT_AGENT_LABEL;
    this.sleep = options.sleep ?? ((ms) => new Promise((resolve) => setTimeout(resolve, ms)));
    this.now = options.now ?? Date.now;
  }

  /** Inicia o pareamento; o humano aprova o código na tela web e `wait` salva a sessão. */
  async beginPairing(): Promise<PairingAttempt> {
    const response = await this.rawFetch("/api/v1/auth/agent/pairings", {
      method: "POST",
      headers: { Accept: "application/json", "Content-Type": "application/json" },
      body: JSON.stringify({ label: this.agentLabel }),
    });
    const text = await response.text();
    if (!response.ok) {
      throw new ApiError(response.status, text);
    }
    const body = JSON.parse(text) as Required<Schemas["PairingStartResponse"]>;
    const { userCode, deviceSecret, expiresIn, interval } = body;
    return {
      userCode,
      approvalUrl: `${this.webBaseUrl}/conta/agentes?codigo=${encodeURIComponent(userCode)}`,
      expiresIn,
      wait: () => this.waitForApproval(deviceSecret, expiresIn, interval),
    };
  }

  private async waitForApproval(
    deviceSecret: string,
    expiresIn: number,
    interval: number,
  ): Promise<PairingOutcome> {
    const deadline = this.now() + expiresIn * 1000;
    let delayMs = interval * 1000;
    while (this.now() < deadline) {
      await this.sleep(delayMs);
      let response: Response;
      try {
        response = await this.rawFetch("/api/v1/auth/agent/pairings/token", {
          method: "POST",
          headers: { Accept: "application/json", "Content-Type": "application/json" },
          body: JSON.stringify({ deviceSecret }),
        });
      } catch {
        continue; // rede instável: tenta de novo no próximo intervalo
      }
      const text = await response.text();
      if (response.ok) {
        this.persistPairedSession(JSON.parse(text) as Required<Schemas["PairingTokenResponse"]>);
        return "approved";
      }
      const code = errorCode(text);
      if (code === "SLOW_DOWN") {
        delayMs += 5000;
      } else if (code === "ACCESS_DENIED") {
        return "denied";
      } else if (code === "PAIRING_EXPIRED" || code === "PAIRING_INVALID") {
        return "expired";
      }
    }
    return "expired";
  }

  private persistPairedSession(body: Required<Schemas["PairingTokenResponse"]>): void {
    this.sessionStore.save({
      accessToken: body.accessToken,
      refreshToken: body.refreshToken,
      refreshCookieName: body.refreshCookieName,
      apiBaseUrl: this.apiBaseUrl,
    });
  }

  async login(email: string, password: string): Promise<LoginResult> {
    const response = await this.rawFetch("/api/v1/auth/login", {
      method: "POST",
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ email, password }),
    });
    const text = await response.text();
    if (!response.ok) {
      throw new ApiError(response.status, text);
    }
    const body = text ? (JSON.parse(text) as Record<string, unknown>) : {};
    if (body.mfaRequired === true) {
      if (typeof body.challengeId !== "string" || typeof body.expiresIn !== "number") {
        throw new Error("Resposta MFA incompleta da API");
      }
      return {
        mfaRequired: true,
        challengeId: body.challengeId,
        expiresIn: body.expiresIn,
      };
    }
    this.persistSessionFromAuthResponse(response, body);
    return {
      authenticated: true,
      expiresIn: typeof body.expiresIn === "number" ? body.expiresIn : DEFAULT_ACCESS_EXPIRES_IN,
    };
  }

  async verifyMfa(challengeId: string, code: string): Promise<LoginSuccess> {
    const response = await this.rawFetch("/api/v1/auth/mfa/verify", {
      method: "POST",
      headers: {
        Accept: "application/json",
        "Content-Type": "application/json",
      },
      body: JSON.stringify({ challengeId, code }),
    });
    const text = await response.text();
    if (!response.ok) {
      throw new ApiError(response.status, text);
    }
    const body = text ? (JSON.parse(text) as Record<string, unknown>) : {};
    this.persistSessionFromAuthResponse(response, body);
    return {
      authenticated: true,
      expiresIn: typeof body.expiresIn === "number" ? body.expiresIn : DEFAULT_ACCESS_EXPIRES_IN,
    };
  }

  async logout(): Promise<void> {
    const session = this.sessionStore.load();
    try {
      if (session) {
        await this.rawFetch("/api/v1/auth/logout", {
          method: "POST",
          headers: {
            Authorization: `Bearer ${session.accessToken}`,
            Accept: "application/json",
          },
        });
      }
    } finally {
      this.sessionStore.clear();
    }
  }

  authStatus(): { authenticated: boolean } {
    return { authenticated: this.sessionStore.load() !== null };
  }

  /** Retorna somente o e-mail; demais campos de /users/me são descartados. */
  async getUserEmail(): Promise<{ email: string }> {
    const user = await this.requestJson<{ email?: unknown }>("/api/v1/users/me");
    if (typeof user.email !== "string" || user.email.length === 0) {
      throw new Error("API response did not include a usable email");
    }
    return { email: user.email };
  }

  listEnvelopes(month?: string): Promise<unknown> {
    return this.requestJson(this.withQuery("/api/v1/envelopes", { month }));
  }

  getEnvelope(id: string): Promise<unknown> {
    return this.requestJson(`/api/v1/envelopes/${encodeURIComponent(id)}`);
  }

  createEnvelope(body: CreateEnvelopeInput): Promise<unknown> {
    return this.requestJson("/api/v1/envelopes", {
      method: "POST",
      body: JSON.stringify(body),
    });
  }

  updateEnvelope(id: string, body: UpdateEnvelopeInput): Promise<unknown> {
    return this.requestJson(`/api/v1/envelopes/${encodeURIComponent(id)}`, {
      method: "PATCH",
      body: JSON.stringify(body),
    });
  }

  listEnvelopeEntries(
    envelopeId: string,
    query: { month?: string; page?: number; size?: number } = {},
  ): Promise<unknown> {
    return this.requestJson(
      this.withQuery(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/entries`, {
        month: query.month,
        kind: "EXPENSE",
        page: query.page?.toString(),
        size: query.size?.toString(),
      }),
    );
  }

  registerExpense(envelopeId: string, input: RegisterEntryInput): Promise<unknown> {
    return this.registerEntry(envelopeId, "EXPENSE", input);
  }

  registerContribution(envelopeId: string, input: RegisterEntryInput): Promise<unknown> {
    return this.registerEntry(envelopeId, "CONTRIBUTION", input);
  }

  private registerEntry(
    envelopeId: string,
    kind: Schemas["RegisterEntryBody"]["kind"],
    input: RegisterEntryInput,
  ): Promise<unknown> {
    return this.requestJson(
      `/api/v1/envelopes/${encodeURIComponent(envelopeId)}/entries`,
      {
        method: "POST",
        body: JSON.stringify({
          kind,
          amount: input.amount,
          occurredAt: input.occurredAt,
          description: input.description ?? null,
        } satisfies Schemas["RegisterEntryBody"]),
      },
    );
  }

  listExpenses(query: {
    from: string;
    to: string;
    q?: string;
    envelopeId?: string;
    page?: number;
    size?: number;
  }): Promise<unknown> {
    return this.get("/api/v1/history", query);
  }

  editExpense(id: string, body: { envelopeId: string; amount: Money; description: string | null }): Promise<unknown> {
    return this.send("PATCH", `/api/v1/ledger/entries/${encodeURIComponent(id)}`, body);
  }

  deleteExpense(id: string): Promise<unknown> {
    return this.send("DELETE", `/api/v1/ledger/entries/${encodeURIComponent(id)}`);
  }

  getPeriodSummary(query: { from: string; to: string }): Promise<unknown> {
    return this.get("/api/v1/history/summary", query);
  }

  getTimeline(query: {
    from: string;
    to: string;
    types?: string;
    q?: string;
    cursor?: string;
    size?: number;
  }): Promise<unknown> {
    return this.get("/api/v1/timeline", query);
  }

  getExpenseSuggestions(): Promise<unknown> {
    return this.get("/api/v1/ledger/expense-suggestions");
  }

  listRecurringEntries(envelopeId: string): Promise<unknown> {
    return this.get(`/api/v1/envelopes/${encodeURIComponent(envelopeId)}/recurring-entries`);
  }

  listPendingRecurring(): Promise<unknown> {
    return this.get("/api/v1/recurring-occurrences/pending");
  }

  listSubscriptions(): Promise<unknown> {
    return this.get("/api/v1/subscriptions");
  }

  getIncome(month?: string): Promise<unknown> {
    return this.get("/api/v1/income", { month });
  }

  changeIncome(amount: string): Promise<unknown> {
    return this.send("PUT", "/api/v1/income", { amount });
  }

  listExtraIncome(month?: string): Promise<unknown> {
    return this.get("/api/v1/income/extra", { month });
  }

  registerExtraIncome(body: { amount: string; description: string; date: string }): Promise<unknown> {
    return this.send("POST", "/api/v1/income/extra", body);
  }

  deleteExtraIncome(id: string): Promise<unknown> {
    return this.send("DELETE", `/api/v1/income/extra/${encodeURIComponent(id)}`);
  }

  getInvestmentSummary(): Promise<unknown> {
    return this.get("/api/v1/investments/summary");
  }

  listAlerts(): Promise<unknown> {
    return this.get("/api/v1/alerts");
  }

  /** Permissão desta sessão de escrever sem confirmação; só `true` explícito libera. */
  async mayWriteUnconfirmed(): Promise<boolean> {
    const body = await this.requestJson<Schemas["CurrentAgentSessionResponse"] | null>(
      "/api/v1/auth/agent/sessions/current",
    );
    return body?.unconfirmedWrites === true;
  }

  getLedgerSummary(month?: string): Promise<unknown> {
    return this.requestJson(this.withQuery("/api/v1/ledger/summary", { month }));
  }

  private persistSessionFromAuthResponse(
    response: Response,
    body: Record<string, unknown>,
  ): void {
    if (typeof body.accessToken !== "string" || body.accessToken.length === 0) {
      throw new Error("Resposta de autenticação sem accessToken");
    }
    const cookie = parseRefreshCookie(readSetCookieHeaders(response.headers));
    if (!cookie) {
      throw new Error("Resposta de autenticação sem cookie de refresh");
    }
    this.sessionStore.save({
      accessToken: body.accessToken,
      refreshToken: cookie.value,
      refreshCookieName: cookie.name,
      apiBaseUrl: this.apiBaseUrl,
    });
  }

  private async refreshSession(usedRefreshToken: string): Promise<void> {
    if (this.refreshInFlight) {
      await this.refreshInFlight;
      return;
    }
    this.refreshInFlight = this.doRefresh(usedRefreshToken).finally(() => {
      this.refreshInFlight = null;
    });
    await this.refreshInFlight;
  }

  /** Serializa a renovação entre processos (lock no arquivo de sessão) e relê antes de renovar. */
  private doRefresh(usedRefreshToken: string): Promise<void> {
    const run = <T>(fn: () => Promise<T>) =>
      this.sessionStore.withLock ? this.sessionStore.withLock(fn) : fn();
    return run(async () => {
      const session = this.sessionStore.load();
      if (!session) {
        throw new AuthRequiredError();
      }
      // Outro processo já rotacionou o refresh: o arquivo tem a sessão nova, basta repetir a chamada.
      if (session.refreshToken !== usedRefreshToken) {
        return;
      }
      await this.exchangeRefresh(session);
    });
  }

  private async exchangeRefresh(session: McpSession): Promise<void> {
    let response: Response;
    try {
      response = await this.rawFetch("/api/v1/auth/refresh", {
        method: "POST",
        headers: {
          Accept: "application/json",
          Cookie: `${session.refreshCookieName}=${session.refreshToken}`,
        },
      });
    } catch {
      throw new TemporaryApiError();
    }
    const text = await response.text();
    if (response.status === 400 || response.status === 401) {
      this.sessionStore.clear();
      throw new AuthRequiredError();
    }
    if (!response.ok) {
      throw new TemporaryApiError();
    }
    const body = text ? (JSON.parse(text) as Record<string, unknown>) : {};
    try {
      this.persistSessionFromAuthResponse(response, body);
    } catch {
      throw new TemporaryApiError();
    }
  }

  private withQuery(
    path: string,
    params: Record<string, string | undefined>,
  ): string {
    const search = new URLSearchParams();
    for (const [key, value] of Object.entries(params)) {
      if (value !== undefined && value !== "") {
        search.set(key, value);
      }
    }
    const qs = search.toString();
    return qs ? `${path}?${qs}` : path;
  }

  private get(path: string, query: Record<string, string | number | undefined> = {}): Promise<unknown> {
    const params = Object.fromEntries(Object.entries(query).map(([key, value]) => [key, value?.toString()]));
    return this.requestJson(this.withQuery(path, params));
  }

  private send(method: string, path: string, body?: unknown): Promise<unknown> {
    return this.requestJson(path, { method, body: body === undefined ? undefined : JSON.stringify(body) });
  }

  private async requestJson<T = unknown>(
    path: string,
    init: RequestInit = {},
    allowRefresh = true,
  ): Promise<T> {
    const session = this.sessionStore.load();
    if (!session) {
      throw new AuthRequiredError();
    }

    const headers = new Headers(init.headers);
    headers.set("Authorization", `Bearer ${session.accessToken}`);
    headers.set("Accept", "application/json");
    if (init.body !== undefined) {
      headers.set("Content-Type", "application/json");
    }

    let response: Response;
    try {
      response = await this.rawFetch(path, { ...init, headers });
    } catch {
      throw new TemporaryApiError();
    }

    if (response.status === 401 && allowRefresh) {
      await this.refreshSession(session.refreshToken);
      return this.requestJson(path, init, false);
    }

    const text = await response.text();
    if (!response.ok) {
      if (response.status === 401) {
        this.sessionStore.clear();
        throw new AuthRequiredError();
      }
      throw new ApiError(response.status, text);
    }
    if (!text) {
      return null as T;
    }
    return JSON.parse(text) as T;
  }

  private rawFetch(path: string, init: RequestInit): Promise<Response> {
    return this.fetchImpl(`${this.apiBaseUrl}${path}`, init);
  }
}
