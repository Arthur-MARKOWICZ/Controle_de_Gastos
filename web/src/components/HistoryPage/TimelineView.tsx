"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { useAuth } from "../../auth/auth-context";
import Link from "next/link";
import { createApiClient, type HistoryItemDTO, type TimelineItemDTO, type TimelineItemType, type TimelineTotalsDTO } from "../../lib/api";
import { formatDateLabel, todaySaoPaulo } from "../../lib/dates";
import { formatBRL, formatMoney } from "../../lib/money";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import { balanceBRL, countLabel, dayHeading, dayTotal, groupByDay, hasDisclosure, monthOf, signedBRL, totalsLabel, TYPE_META } from "./timeline";
import styles from "./TimelineView.module.css";

type Props = {
  from: string;
  to: string;
  types: TimelineItemType[];
  q: string;
  hasFilters: boolean;
  onClearFilters(): void;
  onRegister?(): void;
  /** Item dos diálogos da página; null quando a verba é desconhecida (sem ações). */
  resolveEntry?(item: TimelineItemDTO): HistoryItemDTO | null;
  /** itemId identifica o botão de disclosure para devolver o foco. */
  onEdit?(entry: HistoryItemDTO, itemId: string): void;
  onDelete?(entry: HistoryItemDTO, itemId: string): void;
  onRevisions?(entryId: string, envelopeName: string | undefined, itemId: string): void;
  /** Incrementar recarrega o feed; refreshNote entra no anúncio da recarga. */
  refresh?: number;
  refreshNote?: string;
};

type FeedProps = Props & { onAnnounce(text: string): void; onExhausted(): void };

type State = { items: TimelineItemDTO[]; nextCursor: string | null; totals: TimelineTotalsDTO | null; status: "loading" | "ready" | "error" };

// A chave (from, to, types, q) remonta o estado interno: trocar o filtro recomeça do primeiro item.
export function TimelineView(props: Props) {
  const { from, to, types, q, refresh = 0 } = props;
  const [announcement, setAnnouncement] = useState("");
  const titleRef = useRef<HTMLHeadingElement>(null);
  return (
    <section aria-labelledby="timeline-titulo" className={styles.root}>
      <h2 id="timeline-titulo" ref={titleRef} tabIndex={-1} className={styles.title}>
        Linha do tempo
      </h2>
      {/* Fora do feed: ele remonta a cada filtro e uma região recém-montada não costuma ser anunciada. */}
      <div aria-live="polite" aria-atomic="true" className={styles.srOnly}>
        {announcement}
      </div>
      <TimelineFeed
        key={`${from}|${to}|${types.join(",")}|${q}|${refresh}`}
        {...props}
        onAnnounce={setAnnouncement}
        onExhausted={() => titleRef.current?.focus()}
      />
    </section>
  );
}

function TimelineFeed({
  from,
  to,
  types,
  q,
  hasFilters,
  onClearFilters,
  onRegister,
  onAnnounce,
  onExhausted,
  resolveEntry,
  onEdit,
  onDelete,
  onRevisions,
  refreshNote,
}: FeedProps) {
  const { client } = useAuth();
  const [state, setState] = useState<State>({ items: [], nextCursor: null, totals: null, status: "loading" });
  const [attempt, setAttempt] = useState(0);
  const [loadingMore, setLoadingMore] = useState(false);
  const [moreError, setMoreError] = useState(false);
  const [expanded, setExpanded] = useState<Set<string>>(() => new Set());
  const today = todaySaoPaulo();
  const typesKey = types.join(","); // estabiliza a dependência mesmo se o array mudar de identidade

  // onAnnounce precisa ser estável (setState): o efeito de limpeza depende disso.
  useEffect(() => onAnnounce(""), [onAnnounce]); // limpa ao montar: o mesmo texto volta a ser anunciado

  useEffect(() => {
    let cancelled = false; // descarta resposta atrasada
    createApiClient(client)
      .getTimeline(from, to, { types, q })
      .then((result) => {
        if (cancelled) return;
        const totals = result.totals ?? null;
        setState({ items: result.items, nextCursor: result.nextCursor, totals, status: "ready" });
        const summary = totals ? `${countLabel(result.items.length)}. ${totalsLabel(totals)}` : countLabel(result.items.length);
        onAnnounce(refreshNote ? `${refreshNote} ${summary}` : summary);
      })
      .catch(() => {
        if (!cancelled) setState({ items: [], nextCursor: null, totals: null, status: "error" });
      });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [client, from, to, typesKey, q, attempt]);

  const groups = useMemo(() => groupByDay(state.items), [state.items]);

  function toggle(id: string) {
    setExpanded((prev) => {
      const next = new Set(prev);
      if (!next.delete(id)) next.add(id);
      return next;
    });
  }

  function retryFirst() {
    setState({ items: [], nextCursor: null, totals: null, status: "loading" });
    setAttempt((n) => n + 1);
  }

  async function loadMore() {
    if (!state.nextCursor || loadingMore) return;
    const hadFocus = !!document.activeElement?.closest("[data-load-more]");
    setLoadingMore(true);
    setMoreError(false);
    try {
      const result = await createApiClient(client).getTimeline(from, to, { cursor: state.nextCursor, types, q });
      setState((s) => ({ ...s, items: [...s.items, ...result.items], nextCursor: result.nextCursor }));
      onAnnounce(`${result.items.length} ${result.items.length === 1 ? "evento carregado" : "eventos carregados"}`);
      if (hadFocus && !result.nextCursor) onExhausted();
    } catch {
      setMoreError(true);
    } finally {
      setLoadingMore(false);
    }
  }

  if (state.status === "loading") {
    return (
      <div role="status" aria-busy="true" className={styles.loading}>
        <div className={`${styles.skeleton} ${styles.stripSkeleton}`} data-summary-skeleton aria-hidden="true" />
        <span className={styles.loadingText}>Carregando linha do tempo…</span>
        <div className={styles.skeleton} />
        <div className={styles.skeleton} />
      </div>
    );
  }
  if (state.status === "error") {
    return (
      <Notice tone="danger">
        Não foi possível carregar a linha do tempo.{" "}
        <Button variant="text" onClick={retryFirst}>
          Tentar novamente
        </Button>
      </Notice>
    );
  }
  // Totais vêm só da primeira página; "Carregar mais" não os troca.
  const strip = state.totals && <SummaryStrip totals={state.totals} />;
  if (state.items.length === 0) {
    return (
      <div className={styles.feed}>
        {strip}
        {hasFilters ? (
          <div className={styles.empty}>
            <p>Nenhum evento com esses filtros</p>
            <Button variant="secondary" onClick={onClearFilters}>
              Limpar filtros
            </Button>
          </div>
        ) : (
          <div className={styles.empty}>
            <p>Nenhum evento no período selecionado.</p>
            {onRegister && <Button onClick={onRegister}>Registrar gasto</Button>}
          </div>
        )}
      </div>
    );
  }

  return (
    <div className={styles.feed}>
      {strip}
      {groups.map(([day, items]) => (
        <section key={day} className={styles.day}>
          <header className={styles.dayHeader}>
            <h3>{dayHeading(day, today)}</h3>
            <span className={styles.dayTotal}>{dayTotal(items)}</span>
          </header>
          <ul className={styles.items}>
            {items.map((item) => {
              const meta = TYPE_META[item.type];
              const disclosure = hasDisclosure(item.type);
              const open = expanded.has(item.id);
              const panelId = `timeline-detalhes-${item.id}`;
              const entry = disclosure ? (resolveEntry?.(item) ?? null) : null;
              const isEdit = item.type === "EXPENSE_EDITED";
              const owner = entry?.role === "OWNER";
              // Evento de edição não traz verba: a API decide quem vê as revisões.
              const canRevisions = isEdit ? !!item.entryId && entry?.role !== "PARTICIPANT" : owner;
              return (
                <li key={item.id} className={styles.item} data-tone={meta.tone} data-disclosure={disclosure || undefined}>
                  <span className={styles.icon} aria-hidden="true">
                    {meta.icon}
                  </span>
                  <div className={styles.text}>
                    <span className={styles.label}>{meta.label}</span>
                    <strong>{item.description}</strong>
                    {item.summary && <span className={styles.summary}>{item.summary}</span>}
                  </div>
                  {item.amount && (
                    <span className={styles.amount}>
                      {meta.sign === 0
                        ? formatMoney(item.amount.amount, item.amount.currency)
                        : signedBRL(item.amount.amount, meta.sign, item.amount.currency)}
                    </span>
                  )}
                  {disclosure && (
                    <button
                      type="button"
                      className={styles.toggle}
                      data-disclosure-id={item.id}
                      aria-expanded={open}
                      aria-controls={panelId}
                      aria-label={`Detalhes de ${item.description ?? meta.label}`}
                      onClick={() => toggle(item.id)}
                    >
                      <span aria-hidden="true">{open ? "▴" : "▾"}</span>
                    </button>
                  )}
                  {disclosure && open && (
                    <div id={panelId} className={styles.panel}>
                      <dl className={styles.details}>
                        {entry && (
                          <div>
                            <dt>Verba</dt>
                            <dd>{entry.envelopeName}</dd>
                          </div>
                        )}
                        <div>
                          <dt>Data</dt>
                          <dd>{formatDateLabel(item.occurredAt)}</dd>
                        </div>
                        {item.amount && (
                          <div>
                            <dt>Valor</dt>
                            <dd>{formatMoney(item.amount.amount, item.amount.currency)}</dd>
                          </div>
                        )}
                        {item.description && (
                          <div>
                            <dt>Descrição</dt>
                            <dd>{item.description}</dd>
                          </div>
                        )}
                      </dl>
                      <div className={styles.panelActions}>
                        {!isEdit && owner && entry && (
                          <>
                            <Button variant="secondary" onClick={() => onEdit?.(entry, item.id)}>
                              Editar
                            </Button>
                            <Button variant="secondary" onClick={() => onDelete?.(entry, item.id)}>
                              Excluir
                            </Button>
                          </>
                        )}
                        {canRevisions && (isEdit ? item.entryId : entry?.entry.id) && (
                          <Button
                            variant="secondary"
                            onClick={() => onRevisions?.((isEdit ? item.entryId : entry?.entry.id) as string, entry?.envelopeName, item.id)}
                          >
                            Alterações
                          </Button>
                        )}
                        {!isEdit && (
                          <Link className={styles.openLink} href={`/verbas?month=${monthOf(item.occurredAt)}`}>
                            Abrir verba
                          </Link>
                        )}
                      </div>
                    </div>
                  )}
                </li>
              );
            })}
          </ul>
        </section>
      ))}
      {moreError && (
        <Notice tone="danger">
          Não foi possível carregar mais eventos.{" "}
          <Button variant="text" onClick={() => void loadMore()}>
            Tentar novamente
          </Button>
        </Notice>
      )}
      {state.nextCursor && !moreError && (
        // aria-disabled em vez de busy/disabled: o botão desabilitado perderia o foco durante a carga.
        <Button
          variant="secondary"
          data-load-more
          className={styles.more}
          aria-disabled={loadingMore || undefined}
          aria-busy={loadingMore || undefined}
          onClick={() => void loadMore()}
        >
          Carregar mais
        </Button>
      )}
    </div>
  );
}

function SummaryStrip({ totals }: { totals: TimelineTotalsDTO }) {
  const cells = [
    ["Entradas", formatBRL(totals.income.amount)],
    ["Saídas", formatBRL(totals.expenses.amount)],
    ["Saldo", balanceBRL(totals.balance.amount)],
    ...(totals.foreignExpenses ?? []).map((m) => [`Saídas em ${m.currency}`, formatMoney(m.amount, m.currency)]),
  ];
  return (
    <div role="group" aria-label="Resumo do período" className={styles.strip}>
      {cells.map(([label, value]) => (
        <div key={label} className={styles.stripCell}>
          <span className={styles.stripLabel}>{label}</span>{" "}
          <strong className={styles.stripValue}>{value}</strong>
        </div>
      ))}
    </div>
  );
}
