"use client";

import { FormEvent, useCallback, useEffect, useState } from "react";
import Link from "next/link";
import {
  AuthError,
  type AgentPairingRequest,
  type AgentSession,
  type AuthClient,
} from "../../auth/auth-client";
import { AppShell } from "../AppShell/AppShell";
import { HiddenModuleNotice } from "../HiddenModuleNotice/HiddenModuleNotice";
import { Button } from "../ui/Button";
import { ConfirmDialog } from "../ui/ConfirmDialog";
import { Notice } from "../ui/Notice";
import { PageHeader } from "../ui/PageHeader";
import styles from "./AgentsPage.module.css";

type Props = {
  client: AuthClient;
  email: string;
  /** Código do parâmetro `codigo` da URL (link impresso pelo terminal do agente). */
  initialCode?: string | null;
  onLogout(): void;
};

const INVALID_CODE = "Código inválido, expirado ou já usado. Confira o código no terminal do agente.";

/** Aceita `abcd2345` ou `ABCD-2345` e devolve `ABCD-2345`. */
export function normalizeCode(raw: string): string {
  const compact = raw.replace(/[^a-z0-9]/gi, "").toUpperCase();
  return compact.length === 8 ? `${compact.slice(0, 4)}-${compact.slice(4)}` : compact;
}

type Decision =
  | { step: "idle" }
  | { step: "loading"; code: string }
  | { step: "review"; code: string; request: AgentPairingRequest }
  | { step: "invalid" }
  | { step: "failed"; message: string }
  | { step: "approved" }
  | { step: "denied" };

export function AgentsPage({ client, email, initialCode = null, onLogout }: Props) {
  const [decision, setDecision] = useState<Decision>({ step: "idle" });
  const [agents, setAgents] = useState<AgentSession[] | null>(null);
  const [agentsError, setAgentsError] = useState(false);
  const hasCode = initialCode !== null && initialCode.trim() !== "";

  const review = useCallback(async (rawCode: string) => {
    const code = normalizeCode(rawCode);
    setDecision({ step: "loading", code });
    try {
      const request = await client.agentPairing(code);
      setDecision(request ? { step: "review", code, request } : { step: "invalid" });
    } catch (cause) {
      setDecision({ step: "failed", message: failureMessage(cause) });
    }
  }, [client]);

  useEffect(() => {
    if (hasCode) void review(initialCode); // eslint-disable-line react-hooks/set-state-in-effect
  }, [hasCode, initialCode, review]);

  useEffect(() => {
    let active = true;
    client.agentSessions()
      .then((list) => active && setAgents(list))
      .catch(() => active && setAgentsError(true));
    return () => {
      active = false;
    };
  }, [client]);

  async function decide(action: "approve" | "deny", code: string) {
    try {
      if (action === "approve") await client.approveAgent(code);
      else await client.denyAgent(code);
      setDecision({ step: action === "approve" ? "approved" : "denied" });
    } catch (cause) {
      setDecision(cause instanceof AuthError && cause.kind === "invalid-code"
        ? { step: "invalid" }
        : { step: "failed", message: failureMessage(cause) });
    }
  }

  const pending = decision.step === "review" || decision.step === "loading";

  return (
    <AppShell current="agents" email={email} onLogout={onLogout}>
      <HiddenModuleNotice module="agents" />
      <PageHeader
        eyebrow="Conta"
        title={pending ? "Autorizar agente" : "Agentes de IA"}
        description={pending
          ? "Um agente pediu acesso à sua conta."
          : "Conecte Cursor, Claude e outros ao app sem digitar senha no terminal."}
      />
      <Link className={styles.back} href="/conta/seguranca">← Voltar para segurança</Link>
      <div className={styles.sections}>
        <ApprovalArea
          decision={decision}
          showEntry={!hasCode || decision.step === "invalid"}
          onLookup={review}
          onDecide={decide}
          onReset={() => setDecision({ step: "idle" })}
        />
        <SetupGuide
          apiUrl={client.apiBaseUrl}
          defaultOpen={agents !== null && agents.length === 0 && !hasCode && decision.step === "idle"}
        />
        <IdeasGuide />
        <AgentList
          agents={agents}
          loadFailed={agentsError}
          onRevoke={async (id) => {
            await client.revokeAgent(id);
            setAgents((current) => current && current.filter((agent) => agent.id !== id));
          }}
          onAllow={async (id, allowed) => {
            await client.setAgentUnconfirmedWrites(id, allowed);
            setAgents((current) =>
              current && current.map((agent) => (agent.id === id ? { ...agent, unconfirmedWrites: allowed } : agent)));
          }}
        />
      </div>
    </AppShell>
  );
}

function failureMessage(cause: unknown): string {
  return cause instanceof AuthError && cause.kind === "rate-limit"
    ? "Muitas tentativas. Aguarde alguns minutos antes de tentar de novo."
    : "Não foi possível concluir agora. Tente novamente.";
}

function ApprovalArea({
  decision, showEntry, onLookup, onDecide, onReset,
}: {
  decision: Decision;
  showEntry: boolean;
  onLookup(code: string): void;
  onDecide(action: "approve" | "deny", code: string): Promise<void>;
  onReset(): void;
}) {
  const [typed, setTyped] = useState("");
  const [busy, setBusy] = useState(false);

  if (decision.step === "loading") {
    return <p role="status" aria-busy="true">Verificando o código…</p>;
  }
  if (decision.step === "review") {
    const { code, request } = decision;
    const run = async (action: "approve" | "deny") => {
      setBusy(true);
      await onDecide(action, code);
      setBusy(false);
    };
    return (
      <section className={styles.approval} aria-labelledby="approval-title">
        <h2 id="approval-title" className={styles.visuallyHidden}>Pedido de autorização</h2>
        <p className={styles.codeCaption}>Código exibido no seu terminal</p>
        <p className={styles.code} aria-label={`Código ${code.split("").join(" ")}`}>{code}</p>
        <dl className={styles.facts}>
          <dt>Dispositivo</dt><dd>{request.label}</dd>
          <dt>Pedido</dt><dd>{agoLabel(request.requestedAt)}</dd>
          <dt>Pode</dt><dd>ler dados financeiros; criar, alterar e excluir lançamentos, verbas e renda com confirmação</dd>
          <dt>Não pode</dt><dd>editar perfil, arquivar verba</dd>
        </dl>
        <Notice tone="warning">
          Não reconhece este pedido? Não autorize. Quem tem o código acessa seus gastos.
        </Notice>
        <div className={styles.decisionActions}>
          <Button variant="secondary" disabled={busy} onClick={() => void run("deny")}>Recusar</Button>
          <Button busy={busy} onClick={() => void run("approve")}>Autorizar</Button>
        </div>
      </section>
    );
  }
  if (decision.step === "approved") {
    return (
      <Notice tone="success">
        Agente autorizado. Volte ao terminal: a conexão conclui em instantes.{" "}
        <Button variant="text" onClick={onReset}>Autorizar outro código</Button>
      </Notice>
    );
  }
  if (decision.step === "denied") {
    return (
      <Notice tone="info">
        Pedido recusado. O código deixou de valer.{" "}
        <Button variant="text" onClick={onReset}>Autorizar outro código</Button>
      </Notice>
    );
  }

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (typed.trim()) onLookup(typed);
  };
  return (
    <>
      {decision.step === "invalid" && <Notice tone="danger">{INVALID_CODE}</Notice>}
      {decision.step === "failed" && <Notice tone="danger">{decision.message}</Notice>}
      {showEntry && (
        <section className={styles.card} aria-labelledby="enter-code-title">
          <h2 id="enter-code-title">Autorizar um código</h2>
          <p className={styles.supporting}>Digite o código que o agente mostrou no terminal.</p>
          <form className={styles.codeForm} onSubmit={submit}>
            <label htmlFor="agent-code" className={styles.visuallyHidden}>Código de pareamento</label>
            <input
              id="agent-code"
              className={styles.codeInput}
              value={typed}
              onChange={(event) => setTyped(event.target.value)}
              placeholder="ABCD-2345"
              maxLength={16}
              autoComplete="off"
              autoCapitalize="characters"
              spellCheck={false}
            />
            <Button type="submit" disabled={!typed.trim()}>Continuar</Button>
          </form>
        </section>
      )}
    </>
  );
}

type Host = { id: string; label: string; file: string; snippet(apiUrl: string): string };

const MCP_ENTRY = (apiUrl: string) => `{
  "mcpServers": {
    "controle-gastos": {
      "command": "node",
      "args": ["/caminho/para/controle_gastos/mcp/dist/index.js"],
      "env": {
        "CONTROLE_GASTOS_API_BASE_URL": "${apiUrl}"
      }
    }
  }
}`;

const HOSTS: Host[] = [
  { id: "cursor", label: "Cursor", file: "~/.cursor/mcp.json", snippet: MCP_ENTRY },
  {
    id: "claude-desktop",
    label: "Claude Desktop",
    file: "claude_desktop_config.json (Configurações > Desenvolvedor > Editar configuração)",
    snippet: MCP_ENTRY,
  },
  {
    id: "claude-code",
    label: "Claude Code",
    file: "terminal, na pasta do projeto",
    snippet: (apiUrl) =>
      `claude mcp add controle-gastos -e CONTROLE_GASTOS_API_BASE_URL=${apiUrl} -- node /caminho/para/controle_gastos/mcp/dist/index.js`,
  },
];

function SetupGuide({ apiUrl, defaultOpen }: { apiUrl: string; defaultOpen: boolean }) {
  const [host, setHost] = useState(HOSTS[0]);
  const [copied, setCopied] = useState(false);
  const [toggled, setToggled] = useState<boolean | null>(null);
  const open = toggled ?? defaultOpen;
  const snippet = host.snippet(apiUrl);

  async function copy() {
    try {
      await navigator.clipboard.writeText(snippet);
      setCopied(true);
    } catch {
      setCopied(false);
    }
  }

  return (
    <details
      className={styles.card}
      open={open}
      onToggle={(event) => setToggled(event.currentTarget.open)}
    >
      <summary>Como conectar um agente novo</summary>
      <div className={styles.segmented} role="group" aria-label="Agente">
        {HOSTS.map((option) => (
          <button
            key={option.id}
            type="button"
            aria-pressed={option.id === host.id}
            onClick={() => { setHost(option); setCopied(false); }}
          >
            {option.label}
          </button>
        ))}
      </div>
      <p className={styles.supporting}>
        Onde: <span className={styles.mono}>{host.file}</span>
      </p>
      <div className={styles.snippetBox}>
        <pre className={styles.snippet} tabIndex={0}><code>{snippet}</code></pre>
        <Button variant="secondary" className={styles.copy} onClick={() => void copy()}>
          {copied ? "Copiado" : "Copiar"}
        </Button>
      </div>
      <p className={styles.supporting}>
        Depois rode <span className={styles.mono}>pnpm auth-pair</span> na pasta <span className={styles.mono}>mcp</span>{" "}
        (ou peça ao agente a tool <span className={styles.mono}>login</span>). O terminal mostra um código e um link para
        autorizar aqui. Sua senha não passa pelo terminal nem pelo agente.
      </p>
    </details>
  );
}

type Idea = { title: string; text: string; prompt: string; soon?: boolean };

const IDEAS: Idea[] = [
  {
    title: "Lançar gastos por texto",
    text: "Diga o que gastou e o agente registra na verba certa.",
    prompt: "Registre 45,90 de almoço hoje na verba Alimentação.",
  },
  {
    title: "Resumo do mês",
    text: "Veja quanto sobra em cada verba e onde o mês está apertado.",
    prompt: "Faça um resumo do mês: o que já gastei, o que sobra por verba e onde estou perto do limite.",
  },
  {
    title: "Montar verbas a partir de uma lista",
    text: "Cole seus gastos fixos e o agente cria as verbas.",
    prompt: "Crie verbas mensais para: aluguel 1.500, mercado 800, transporte 300 e lazer 250.",
  },
  {
    title: "Importar o extrato da B3",
    text: "Baixe você mesmo o extrato de negociação na Área do Investidor da B3 e peça ao agente para ler o arquivo. Nunca passe sua senha da B3 ao agente. O app não tem vínculo com a B3.",
    prompt: "Leia o arquivo de extrato da B3 em <caminho> e liste as operações que faltam na minha carteira.",
    soon: true,
  },
];

function IdeasGuide() {
  const [copied, setCopied] = useState<string | null>(null);

  async function copy(idea: Idea) {
    try {
      await navigator.clipboard.writeText(idea.prompt);
      setCopied(idea.title);
    } catch {
      setCopied(null);
    }
  }

  return (
    <section className={styles.card} aria-labelledby="ideas-title">
      <h2 id="ideas-title">O que pedir ao agente</h2>
      <p className={styles.supporting}>Copie um pedido e cole no seu agente já conectado.</p>
      <ul className={styles.ideas}>
        {IDEAS.map((idea) => (
          <li key={idea.title} className={styles.idea}>
            <strong>{idea.title}{idea.soon ? " (em breve)" : ""}</strong>
            <span className={styles.supporting}>{idea.text}</span>
            <span className={styles.mono}>{idea.prompt}</span>
            {!idea.soon && (
              <Button variant="secondary" onClick={() => void copy(idea)}>
                {copied === idea.title ? "Copiado" : "Copiar pedido"}
              </Button>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}

function AgentList({
  agents, loadFailed, onRevoke, onAllow,
}: {
  agents: AgentSession[] | null;
  loadFailed: boolean;
  onRevoke(id: string): Promise<void>;
  onAllow(id: string, allowed: boolean): Promise<void>;
}) {
  const [target, setTarget] = useState<AgentSession | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [allowing, setAllowing] = useState<AgentSession | null>(null);
  const [saving, setSaving] = useState(false);

  async function allow(id: string, allowed: boolean) {
    setSaving(true);
    try {
      await onAllow(id, allowed);
      setError(null);
    } catch {
      setError("Não foi possível salvar a permissão agora. Tente novamente.");
    } finally {
      setAllowing(null);
      setSaving(false);
    }
  }

  async function confirmRevoke() {
    if (!target) return;
    setBusy(true);
    try {
      await onRevoke(target.id);
      setTarget(null);
      setError(null);
    } catch {
      setError("Não foi possível revogar agora. Tente novamente.");
      setTarget(null);
    } finally {
      setBusy(false);
    }
  }

  return (
    <details className={styles.card}>
      <summary>Agentes conectados{agents ? ` (${agents.length})` : ""}</summary>
      {error && <Notice tone="danger">{error}</Notice>}
      {loadFailed ? (
        <Notice tone="danger">Não foi possível carregar os agentes conectados.</Notice>
      ) : agents === null ? (
        <p role="status" aria-busy="true">Carregando…</p>
      ) : agents.length === 0 ? (
        <p className={styles.supporting}>
          Nenhum agente conectado. Siga o passo a passo acima, rode <span className={styles.mono}>pnpm auth-pair</span> e
          autorize o código aqui.
        </p>
      ) : (
        <>
        <p className={styles.supporting}>
          Apps de IA que não pedem sua confirmação só consultam, a menos que você permita a escrita no agente.
        </p>
        <ul className={styles.agents}>
          {agents.map((agent) => (
            <li key={agent.id} className={styles.agent}>
              <div>
                <strong>{agent.label}</strong>
                <small>Conectado em {dateLabel(agent.createdAt)} · último uso {lastUseLabel(agent.lastUsedAt)}</small>
              </div>
              <Button variant="danger" aria-label={`Revogar ${agent.label}`} onClick={() => setTarget(agent)}>
                Revogar
              </Button>
              <label className={styles.permission}>
                <input
                  type="checkbox"
                  checked={agent.unconfirmedWrites}
                  disabled={saving}
                  onChange={(event) =>
                    event.target.checked ? setAllowing(agent) : void allow(agent.id, false)}
                />
                Permitir escrita e exclusão sem confirmação
              </label>
            </li>
          ))}
        </ul>
        </>
      )}
      <ConfirmDialog
        open={target !== null}
        title="Revogar agente?"
        message={`${target?.label ?? "O agente"} perde o acesso à sua conta imediatamente. Para conectar de novo será preciso parear outra vez.`}
        confirmLabel="Revogar"
        busy={busy}
        onConfirm={() => void confirmRevoke()}
        onCancel={() => setTarget(null)}
      />
      <ConfirmDialog
        open={allowing !== null}
        title="Permitir sem confirmação?"
        message={`${allowing?.label ?? "O agente"} poderá criar, alterar e excluir seus dados sem perguntar. Uma exclusão pode não ter volta, e o risco é seu.`}
        confirmLabel="Permitir"
        busy={saving}
        onConfirm={() => allowing && void allow(allowing.id, true)}
        onCancel={() => setAllowing(null)}
      />
    </details>
  );
}

function dateLabel(iso: string): string {
  return new Date(iso).toLocaleDateString("pt-BR", { day: "2-digit", month: "2-digit" });
}

function agoLabel(iso: string, now = Date.now()): string {
  const seconds = Math.max(0, Math.round((now - new Date(iso).getTime()) / 1000));
  if (seconds < 60) return `há ${seconds} s`;
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `há ${minutes} min`;
  return `há ${Math.round(minutes / 60)} h`;
}

function lastUseLabel(iso: string, now = Date.now()): string {
  const days = Math.floor((now - new Date(iso).getTime()) / 86_400_000);
  if (days < 1) return "hoje";
  return days === 1 ? "há 1 dia" : `há ${days} dias`;
}
