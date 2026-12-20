import {
  chmodSync,
  closeSync,
  mkdirSync,
  openSync,
  readFileSync,
  statSync,
  unlinkSync,
  writeFileSync,
} from "node:fs";
import { dirname, join } from "node:path";
import { homedir } from "node:os";

export type McpSession = {
  accessToken: string;
  refreshToken: string;
  refreshCookieName: string;
  apiBaseUrl: string;
};

export interface SessionStore {
  load(): McpSession | null;
  save(session: McpSession): void;
  clear(): void;
  /** Exclusão mútua entre processos que renovam a mesma sessão; ausente = sem lock. */
  withLock?<T>(fn: () => Promise<T>): Promise<T>;
}

const LOCK_WAIT_MS = 10_000;
const LOCK_STALE_MS = 30_000;
const LOCK_RETRY_MS = 25;

export class MemorySessionStore implements SessionStore {
  private session: McpSession | null = null;

  constructor(initial?: McpSession | null) {
    this.session = initial ?? null;
  }

  load(): McpSession | null {
    return this.session;
  }

  save(session: McpSession): void {
    this.session = { ...session };
  }

  clear(): void {
    this.session = null;
  }
}

export function defaultSessionPath(): string {
  return join(homedir(), ".config", "controle-gastos", "mcp-session.json");
}

export class FileSessionStore implements SessionStore {
  constructor(private readonly filePath: string) {}

  load(): McpSession | null {
    try {
      const raw = readFileSync(this.filePath, "utf8");
      const parsed = JSON.parse(raw) as Partial<McpSession>;
      if (
        typeof parsed.accessToken !== "string" ||
        typeof parsed.refreshToken !== "string" ||
        typeof parsed.refreshCookieName !== "string" ||
        typeof parsed.apiBaseUrl !== "string"
      ) {
        return null;
      }
      return {
        accessToken: parsed.accessToken,
        refreshToken: parsed.refreshToken,
        refreshCookieName: parsed.refreshCookieName,
        apiBaseUrl: parsed.apiBaseUrl,
      };
    } catch {
      return null;
    }
  }

  save(session: McpSession): void {
    mkdirSync(dirname(this.filePath), { recursive: true });
    writeFileSync(this.filePath, `${JSON.stringify(session, null, 2)}\n`, {
      encoding: "utf8",
      mode: 0o600,
    });
    try {
      chmodSync(this.filePath, 0o600);
    } catch {
      // best-effort on platforms that ignore mode
    }
  }

  /**
   * Lock por arquivo `<sessão>.lock` criado de forma exclusiva.
   * shortcut: lock velho (>30 s) é roubado e, passado o prazo de espera, segue sem lock;
   * a releitura antes de renovar continua protegendo. Trocar por flock se houver uso pesado.
   */
  async withLock<T>(fn: () => Promise<T>): Promise<T> {
    const lockPath = `${this.filePath}.lock`;
    mkdirSync(dirname(lockPath), { recursive: true });
    const deadline = Date.now() + LOCK_WAIT_MS;
    let held = false;
    while (!held && Date.now() < deadline) {
      try {
        closeSync(openSync(lockPath, "wx", 0o600));
        held = true;
      } catch (error) {
        if ((error as NodeJS.ErrnoException).code !== "EEXIST") {
          throw error;
        }
        try {
          if (Date.now() - statSync(lockPath).mtimeMs > LOCK_STALE_MS) {
            unlinkSync(lockPath);
            continue;
          }
        } catch {
          continue; // lock sumiu entre o open e o stat
        }
        await new Promise((resolve) => setTimeout(resolve, LOCK_RETRY_MS));
      }
    }
    try {
      return await fn();
    } finally {
      if (held) {
        try {
          unlinkSync(lockPath);
        } catch {
          // já removido
        }
      }
    }
  }

  clear(): void {
    try {
      unlinkSync(this.filePath);
    } catch {
      // already absent
    }
  }
}
