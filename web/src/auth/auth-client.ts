import { currentEndpoint, unsubscribeThisBrowser } from "../lib/web-push";

export type CurrentUser = {
  id: string;
  email: string;
  emailVerified: boolean;
  createdAt: string;
  updatedAt: string;
};

type TokenResponse = {
  accessToken: string;
  tokenType: "Bearer";
  expiresIn: 900;
};

type MfaChallengeResponse = {
  mfaRequired: true;
  challengeId: string;
  expiresIn: number;
};

export type MfaEnrollmentStart = {
  otpauthUri: string;
  qrImageDataUri: string;
  manualEntryKey: string;
  pendingExpiresAt: string;
};

export type MfaStatus = {
  status: "DISABLED" | "PENDING" | "ENABLED";
  pendingExpiresAt: string | null;
};

export type OAuthProviderName = "google" | "github";

export type LoginMethods = {
  hasPassword: boolean;
  linkedProviders: OAuthProviderName[];
};

export type AgentPairingRequest = {
  label: string;
  requestedAt: string;
  expiresAt: string;
};

export type AgentSession = {
  id: string;
  label: string;
  createdAt: string;
  lastUsedAt: string;
  unconfirmedWrites: boolean;
};

export class AuthError extends Error {
  constructor(
    public readonly kind: "credentials" | "expired" | "rate-limit" | "unexpected" | "mfa-required" | "invalid-code",
    public readonly challengeId?: string,
  ) {
    super(kind);
  }
}

export class AuthClient {
  private accessToken?: string;
  private refreshPromise?: Promise<boolean>;

  constructor(
    private readonly apiUrl = process.env.NEXT_PUBLIC_API_URL ?? "http://localhost:8080",
    private readonly onSessionExpired: () => void = () => undefined,
  ) {}

  get apiBaseUrl(): string {
    return this.apiUrl.replace(/\/+$/, "");
  }

  /** Pedido de pareamento pendente; `null` para código inválido, expirado, usado ou recusado. */
  async agentPairing(userCode: string): Promise<AgentPairingRequest | null> {
    const response = await this.request(`/api/v1/auth/agent/pairings/${encodeURIComponent(userCode)}`, {}, true, false);
    if (response.status === 404) return null;
    if (!response.ok) throw await this.error(response);
    return response.json() as Promise<AgentPairingRequest>;
  }

  async approveAgent(userCode: string): Promise<void> {
    await this.decideAgent("approve", userCode);
  }

  async denyAgent(userCode: string): Promise<void> {
    await this.decideAgent("deny", userCode);
  }

  async agentSessions(): Promise<AgentSession[]> {
    const response = await this.request("/api/v1/auth/agent/sessions", {}, true, false);
    if (!response.ok) throw await this.error(response);
    return response.json() as Promise<AgentSession[]>;
  }

  async revokeAgent(id: string): Promise<void> {
    const response = await this.request(`/api/v1/auth/agent/sessions/${encodeURIComponent(id)}`, { method: "DELETE" });
    if (!response.ok && response.status !== 404) throw await this.error(response);
  }

  async setAgentUnconfirmedWrites(id: string, allowed: boolean): Promise<void> {
    const response = await this.request(`/api/v1/auth/agent/sessions/${encodeURIComponent(id)}/unconfirmed-writes`, {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ allowed }),
    });
    if (!response.ok) throw await this.error(response);
  }

  private async decideAgent(action: "approve" | "deny", userCode: string): Promise<void> {
    const response = await this.request(`/api/v1/auth/agent/pairings/${action}`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ userCode }),
    });
    if (response.status === 400 || response.status === 404) throw new AuthError("invalid-code");
    if (!response.ok) throw await this.error(response);
  }

  async register(email: string, password: string): Promise<void> {
    const response = await fetch(`${this.apiUrl}/api/v1/auth/register`, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email, password }),
    });
    if (!response.ok) throw await this.error(response);
  }

  async login(email: string, password: string): Promise<CurrentUser> {
    const response = await fetch(`${this.apiUrl}/api/v1/auth/login`, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email, password }),
    });
    if (!response.ok) throw await this.error(response);
    const body = await response.json() as TokenResponse | MfaChallengeResponse;
    if ("mfaRequired" in body) {
      throw new AuthError("mfa-required", body.challengeId);
    }
    this.remember(body);
    return this.currentUser();
  }

  async startOAuth(provider: OAuthProviderName): Promise<void> {
    const response = await fetch(`${this.apiUrl}/api/v1/auth/oauth/${provider}/authorize-url`, {
      method: "POST",
      credentials: "include",
    });
    if (!response.ok) throw await this.error(response);
    const body = await response.json() as { authorizationUrl: string };
    window.location.href = body.authorizationUrl;
  }

  async connectOAuth(provider: OAuthProviderName): Promise<void> {
    const response = await this.request(`/api/v1/auth/oauth/${provider}/authorize-url`, { method: "POST" });
    if (!response.ok) throw new Error(await this.problemDetail(response));
    const body = await response.json() as { authorizationUrl: string };
    window.location.href = body.authorizationUrl;
  }

  async unlinkProvider(provider: OAuthProviderName): Promise<void> {
    const response = await this.request(`/api/v1/auth/oauth/${provider}`, { method: "DELETE" });
    if (!response.ok) throw new Error(await this.problemDetail(response));
  }

  async requestEmailVerification(): Promise<void> {
    const response = await this.request("/api/v1/auth/email-verification", { method: "POST" });
    if (!response.ok) throw await this.error(response);
  }

  /** `false` quando a API recusa o link (inválido, expirado, usado ou de outra conta). */
  async confirmEmail(token: string): Promise<boolean> {
    const response = await this.request("/api/v1/auth/email-verification/confirm", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token }),
    });
    if (response.status === 400) return false;
    if (!response.ok) throw await this.error(response);
    return true;
  }

  async addPassword(password: string): Promise<void> {
    const response = await this.request("/api/v1/auth/password", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ password }),
    });
    if (!response.ok) throw new Error(await this.problemDetail(response));
  }

  async loginMethods(): Promise<LoginMethods> {
    const response = await this.request("/api/v1/auth/login-methods", {}, false, false);
    if (!response.ok) throw await this.error(response);
    const body = await response.json() as { hasPassword: boolean; linkedProviders: string[] };
    return {
      hasPassword: body.hasPassword,
      linkedProviders: body.linkedProviders.map((provider) => provider.toLowerCase() as OAuthProviderName),
    };
  }

  async verifyMfa(challengeId: string, code: string): Promise<CurrentUser> {
    const response = await fetch(`${this.apiUrl}/api/v1/auth/mfa/verify`, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ challengeId, code }),
    });
    if (!response.ok) throw await this.error(response);
    this.remember(await response.json() as TokenResponse);
    return this.currentUser();
  }

  async verifyRecoveryCode(challengeId: string, recoveryCode: string): Promise<string> {
    const response = await fetch(`${this.apiUrl}/api/v1/auth/mfa/recovery`, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ challengeId, recoveryCode }),
    });
    if (!response.ok) throw await this.error(response);
    const body = await response.json() as { restrictedToken: string };
    return body.restrictedToken;
  }

  async startMfaEnrollment(password: string, restrictedToken?: string): Promise<MfaEnrollmentStart> {
    const response = await this.mfaRequest("/api/v1/mfa/enroll", restrictedToken, {
      method: "POST",
      body: JSON.stringify({ password }),
    });
    if (!response.ok) throw await this.error(response);
    return response.json() as Promise<MfaEnrollmentStart>;
  }

  async confirmMfaEnrollment(code: string, restrictedToken?: string): Promise<string[]> {
    const response = await this.mfaRequest("/api/v1/mfa/enroll/confirm", restrictedToken, {
      method: "POST",
      body: JSON.stringify({ code }),
    });
    if (!response.ok) throw await this.error(response);
    const body = await response.json() as { recoveryCodes: string[] };
    return body.recoveryCodes;
  }

  async disableMfa(password: string): Promise<void> {
    const response = await this.request("/api/v1/mfa/disable", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ password }),
    });
    if (!response.ok) throw await this.error(response);
  }

  async regenerateRecoveryCodes(password: string): Promise<string[]> {
    const response = await this.request("/api/v1/mfa/recovery-codes", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ password }),
    });
    if (!response.ok) throw await this.error(response);
    const body = await response.json() as { recoveryCodes: string[] };
    return body.recoveryCodes;
  }

  async mfaStatus(): Promise<MfaStatus> {
    const response = await this.request("/api/v1/mfa/status", {}, false, false);
    if (!response.ok) throw await this.error(response);
    return response.json() as Promise<MfaStatus>;
  }

  async requestPasswordReset(email: string): Promise<void> {
    const response = await fetch(`${this.apiUrl}/api/v1/auth/password-reset-requests`, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email }),
    });
    if (!response.ok) throw await this.error(response);
  }

  async resetPassword(token: string, newPassword: string): Promise<void> {
    const response = await fetch(`${this.apiUrl}/api/v1/auth/password-resets`, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token, newPassword }),
    });
    if (!response.ok) throw await this.error(response);
    this.accessToken = undefined;
  }

  async restore(): Promise<CurrentUser | null> {
    if (!await this.refresh()) return null;
    try {
      return await this.currentUser();
    } catch {
      this.accessToken = undefined;
      return null;
    }
  }

  refresh(): Promise<boolean> {
    if (!this.refreshPromise) {
      this.refreshPromise = this.withBrowserLock(async () => {
        try {
          const response = await fetch(`${this.apiUrl}/api/v1/auth/refresh`, {
            method: "POST",
            credentials: "include",
          });
          if (!response.ok) {
            this.accessToken = undefined;
            return false;
          }
          this.remember(await response.json() as TokenResponse);
          return true;
        } catch {
          this.accessToken = undefined;
          return false;
        }
      }).finally(() => {
        this.refreshPromise = undefined;
      });
    }
    return this.refreshPromise;
  }

  async logout(): Promise<void> {
    const token = this.accessToken;
    try {
      if (token) {
        await this.forgetPushSubscription(token);
        await fetch(`${this.apiUrl}/api/v1/auth/logout`, {
          method: "POST",
          credentials: "include",
          headers: { Authorization: `Bearer ${token}` },
        });
      }
    } finally {
      this.accessToken = undefined;
    }
  }

  /**
   * Este navegador deixa de receber avisos da conta que está saindo (ADR-0033).
   * Falhas aqui nunca impedem o logout.
   */
  private async forgetPushSubscription(token: string): Promise<void> {
    try {
      const endpoint = await currentEndpoint();
      if (!endpoint) return;
      await fetch(`${this.apiUrl}/api/v1/notifications/web-push/subscriptions/remove`, {
        method: "POST",
        credentials: "include",
        headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
        body: JSON.stringify({ endpoint }),
      });
      await unsubscribeThisBrowser();
    } catch {
      // Sem service worker ou sem rede: a assinatura expira sozinha (404/410) no próximo envio.
    }
  }

  async request(path: string, init: RequestInit = {}, retry = true, notifyExpiration = true): Promise<Response> {
    const headers = new Headers(init.headers);
    if (this.accessToken) headers.set("Authorization", `Bearer ${this.accessToken}`);
    const response = await fetch(`${this.apiUrl}${path}`, { ...init, credentials: "include", headers });
    if (response.status !== 401) return response;
    if (!retry) {
      if (notifyExpiration) this.onSessionExpired();
      return response;
    }
    if (!await this.refresh()) {
      this.onSessionExpired();
      return response;
    }
    return this.request(path, init, false, notifyExpiration);
  }

  private async mfaRequest(path: string, restrictedToken: string | undefined, init: RequestInit): Promise<Response> {
    if (!restrictedToken) {
      return this.request(path, { ...init, headers: { "Content-Type": "application/json", ...init.headers } });
    }
    const headers = new Headers(init.headers);
    headers.set("Content-Type", "application/json");
    headers.set("Authorization", `Bearer ${restrictedToken}`);
    return fetch(`${this.apiUrl}${path}`, { ...init, credentials: "include", headers });
  }

  private async currentUser(): Promise<CurrentUser> {
    const response = await this.request("/api/v1/users/me", {}, false, false);
    if (!response.ok) throw new AuthError("expired");
    return response.json() as Promise<CurrentUser>;
  }

  private remember(tokens: TokenResponse) {
    this.accessToken = tokens.accessToken;
  }

  private async problemDetail(response: Response): Promise<string> {
    try {
      const body = await response.json() as { detail?: string };
      return body.detail ?? "Não foi possível concluir a operação.";
    } catch {
      return "Não foi possível concluir a operação.";
    }
  }

  private async error(response: Response): Promise<AuthError> {
    if (response.status === 401) return new AuthError("credentials");
    if (response.status === 429) return new AuthError("rate-limit");
    return new AuthError("unexpected");
  }

  private withBrowserLock<T>(operation: () => Promise<T>): Promise<T> {
    const locks = typeof navigator === "undefined" ? undefined : navigator.locks;
    if (!locks) return operation();
    return new Promise<T>((resolve, reject) => {
      void locks.request("controle-gastos-auth-refresh", async () => {
        try {
          resolve(await operation());
        } catch (cause) {
          reject(cause);
        }
      }).catch(reject);
    });
  }
}
