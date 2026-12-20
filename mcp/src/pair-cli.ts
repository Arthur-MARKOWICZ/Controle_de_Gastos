#!/usr/bin/env node
import { realpathSync } from "node:fs";
import { stdout as output } from "node:process";
import { fileURLToPath } from "node:url";
import { ControleGastosApiClient } from "./api-client.js";
import { loadConfig } from "./config.js";
import { FileSessionStore } from "./session-store.js";

export type PairCliDeps = {
  env?: NodeJS.ProcessEnv;
  write?: (text: string) => void;
  fetchImpl?: typeof fetch;
  sleep?: (ms: number) => Promise<void>;
  now?: () => number;
};

/** Pareamento pelo terminal: mostra código e link, espera a aprovação e salva a sessão. */
export async function runPairCli(deps: PairCliDeps = {}): Promise<number> {
  const config = loadConfig(deps.env);
  const write = deps.write ?? ((text: string) => output.write(text));
  const client = new ControleGastosApiClient({
    apiBaseUrl: config.apiBaseUrl,
    sessionStore: new FileSessionStore(config.sessionPath),
    fetchImpl: deps.fetchImpl,
    webBaseUrl: config.webBaseUrl,
    agentLabel: config.agentLabel,
    sleep: deps.sleep,
    now: deps.now,
  });

  write(`API: ${config.apiBaseUrl}\n`);
  write(`Sessão: ${config.sessionPath}\n`);
  let attempt;
  try {
    attempt = await client.beginPairing();
  } catch {
    write("Não foi possível iniciar o pareamento. Verifique a URL da API e tente de novo.\n");
    return 1;
  }
  write(`Código: ${attempt.userCode}\n`);
  write(`Abra no navegador e autorize: ${attempt.approvalUrl}\n`);
  write(`Aguardando aprovação (expira em ${Math.round(attempt.expiresIn / 60)} min)...\n`);

  const outcome = await attempt.wait();
  if (outcome === "approved") {
    write("Agente conectado. Sessão salva; pode voltar ao chat.\n");
    return 0;
  }
  write(
    outcome === "denied"
      ? "Pedido recusado na tela web. Nenhuma sessão foi salva.\n"
      : "O código expirou sem aprovação. Rode o pareamento de novo.\n",
  );
  return 1;
}

/** Só executa quando chamado como programa (bin ou `tsx`), nunca ao ser importado. */
function isEntryPoint(): boolean {
  const entry = process.argv[1];
  if (!entry) return false;
  try {
    return realpathSync(entry) === realpathSync(fileURLToPath(import.meta.url));
  } catch {
    return false;
  }
}

if (isEntryPoint()) {
  runPairCli()
    .then((code) => {
      process.exitCode = code;
    })
    .catch((error: unknown) => {
      console.error(error instanceof Error ? error.message : "auth-pair failed");
      process.exit(1);
    });
}
