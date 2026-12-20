import { hostname } from "node:os";
import { defaultSessionPath } from "./session-store.js";

export type McpConfig = {
  apiBaseUrl: string;
  /** Origem da tela web de aprovação; padrão = origem da API. */
  webBaseUrl: string;
  sessionPath: string;
  agentLabel: string;
};

const MAX_LABEL_LENGTH = 80;

export function loadConfig(
  env: NodeJS.ProcessEnv = process.env,
): McpConfig {
  const apiBaseUrl = (env.CONTROLE_GASTOS_API_BASE_URL ?? "").trim().replace(/\/+$/, "");
  const sessionPath = (env.CONTROLE_GASTOS_SESSION_PATH ?? "").trim() || defaultSessionPath();

  if (!apiBaseUrl) {
    throw new Error("CONTROLE_GASTOS_API_BASE_URL is required");
  }
  if (!/^https?:\/\//i.test(apiBaseUrl)) {
    throw new Error("CONTROLE_GASTOS_API_BASE_URL must be an http(s) origin");
  }

  const webBaseUrl = (env.CONTROLE_GASTOS_WEB_BASE_URL ?? "").trim().replace(/\/+$/, "") || apiBaseUrl;
  if (!/^https?:\/\//i.test(webBaseUrl)) {
    throw new Error("CONTROLE_GASTOS_WEB_BASE_URL must be an http(s) origin");
  }
  const agentLabel = (env.CONTROLE_GASTOS_AGENT_LABEL ?? "").trim() || `Agente MCP em ${hostname()}`;

  return { apiBaseUrl, webBaseUrl, sessionPath, agentLabel: agentLabel.slice(0, MAX_LABEL_LENGTH) };
}
