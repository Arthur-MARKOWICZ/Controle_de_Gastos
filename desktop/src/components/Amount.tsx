import { formatMoney } from "../lib/money";

/**
 * Valor monetário para leitura.
 *
 * O texto visível é formatado em pt-BR, e `data-amount` guarda a string
 * decimal exata que a API devolveu — nada se perde na formatação.
 */
export function Amount({
  plain,
  currency,
  className,
  label,
}: {
  plain: string;
  /** Padrão: BRL. */
  currency?: string;
  className?: string;
  label?: string;
}) {
  return (
    <span className={className} data-amount={plain} aria-label={label}>
      {formatMoney(plain, currency)}
    </span>
  );
}
