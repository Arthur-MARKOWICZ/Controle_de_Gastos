const KEY = "controle-gastos-return-to";
const ALLOWED_PATHS = ["/conta/agentes", "/verificar-email"];

/**
 * O login social sai da página e volta por /oauth/callback. Guarda a rota de agentes
 * (com o código de pareamento) para retomá-la depois; qualquer outra rota é ignorada.
 */
export function rememberReturnTo(location: Pick<Location, "pathname" | "search">): void {
  if (ALLOWED_PATHS.includes(location.pathname)) {
    sessionStorage.setItem(KEY, `${location.pathname}${location.search}`);
  }
}

/** Devolve a rota guardada uma única vez; só aceita os caminhos permitidos (sem redirecionamento aberto). */
export function takeReturnTo(): string | null {
  const stored = sessionStorage.getItem(KEY);
  sessionStorage.removeItem(KEY);
  if (!stored) return null;
  return ALLOWED_PATHS.some((path) => stored === path || stored.startsWith(`${path}?`)) ? stored : null;
}
