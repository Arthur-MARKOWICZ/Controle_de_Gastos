const KEY = "controle-gastos-return-to";
const ALLOWED_PATH = "/conta/agentes";

/**
 * O login social sai da página e volta por /oauth/callback. Guarda a rota de agentes
 * (com o código de pareamento) para retomá-la depois; qualquer outra rota é ignorada.
 */
export function rememberReturnTo(location: Pick<Location, "pathname" | "search">): void {
  if (location.pathname === ALLOWED_PATH) {
    sessionStorage.setItem(KEY, `${location.pathname}${location.search}`);
  }
}

/** Devolve a rota guardada uma única vez; só aceita o caminho permitido (sem redirecionamento aberto). */
export function takeReturnTo(): string | null {
  const stored = sessionStorage.getItem(KEY);
  sessionStorage.removeItem(KEY);
  if (!stored) return null;
  return stored === ALLOWED_PATH || stored.startsWith(`${ALLOWED_PATH}?`) ? stored : null;
}
