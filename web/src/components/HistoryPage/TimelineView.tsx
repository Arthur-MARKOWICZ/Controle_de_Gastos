"use client";

import { useEffect, useMemo, useState } from "react";
import { useAuth } from "../../auth/auth-context";
import { createApiClient, type TimelineItemDTO, type TimelineItemType } from "../../lib/api";
import { todaySaoPaulo } from "../../lib/dates";
import { formatBRL } from "../../lib/money";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import { dayHeading, dayTotal, groupByDay, signedBRL, TYPE_META } from "./timeline";
import styles from "./TimelineView.module.css";

type Props = {
  from: string;
  to: string;
  types: TimelineItemType[];
  q: string;
  hasFilters: boolean;
  onClearFilters(): void;
};

type State = { items: TimelineItemDTO[]; nextCursor: string | null; status: "loading" | "ready" | "error" };

// A chave (from, to, types, q) remonta o estado interno: trocar o filtro recomeça do primeiro item.
export function TimelineView(props: Props) {
  const { from, to, types, q } = props;
  return (
    <section aria-labelledby="timeline-titulo" className={styles.root}>
      <h2 id="timeline-titulo" className={styles.title}>
        Linha do tempo
      </h2>
      <TimelineFeed key={`${from}|${to}|${types.join(",")}|${q}`} {...props} />
    </section>
  );
}

function TimelineFeed({ from, to, types, q, hasFilters, onClearFilters }: Props) {
  const { client } = useAuth();
  const [state, setState] = useState<State>({ items: [], nextCursor: null, status: "loading" });
  const [attempt, setAttempt] = useState(0);
  const [loadingMore, setLoadingMore] = useState(false);
  const [moreError, setMoreError] = useState(false);
  const today = todaySaoPaulo();
  const typesKey = types.join(","); // estabiliza a dependência mesmo se o array mudar de identidade

  useEffect(() => {
    let cancelled = false; // descarta resposta atrasada
    createApiClient(client)
      .getTimeline(from, to, { types, q })
      .then((result) => {
        if (!cancelled) setState({ items: result.items, nextCursor: result.nextCursor, status: "ready" });
      })
      .catch(() => {
        if (!cancelled) setState({ items: [], nextCursor: null, status: "error" });
      });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [client, from, to, typesKey, q, attempt]);

  const groups = useMemo(() => groupByDay(state.items), [state.items]);

  function retryFirst() {
    setState({ items: [], nextCursor: null, status: "loading" });
    setAttempt((n) => n + 1);
  }

  async function loadMore() {
    if (!state.nextCursor) return;
    setLoadingMore(true);
    setMoreError(false);
    try {
      const result = await createApiClient(client).getTimeline(from, to, { cursor: state.nextCursor, types, q });
      setState((s) => ({ ...s, items: [...s.items, ...result.items], nextCursor: result.nextCursor }));
    } catch {
      setMoreError(true);
    } finally {
      setLoadingMore(false);
    }
  }

  if (state.status === "loading") {
    return (
      <div role="status" aria-busy="true" className={styles.loading}>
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
  if (state.items.length === 0) {
    return hasFilters ? (
      <div className={styles.empty}>
        <p>Nenhum evento com esses filtros</p>
        <Button variant="secondary" onClick={onClearFilters}>
          Limpar filtros
        </Button>
      </div>
    ) : (
      <p className={styles.empty}>Nenhum evento no período selecionado.</p>
    );
  }

  return (
    <div className={styles.feed}>
      {groups.map(([day, items]) => (
        <section key={day} className={styles.day}>
          <header className={styles.dayHeader}>
            <h3>{dayHeading(day, today)}</h3>
            <span className={styles.dayTotal}>{dayTotal(items)}</span>
          </header>
          <ul className={styles.items}>
            {items.map((item) => {
              const meta = TYPE_META[item.type];
              return (
                <li key={item.id} className={styles.item} data-tone={meta.tone}>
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
                      {meta.sign === 0 ? formatBRL(item.amount.amount) : signedBRL(item.amount.amount, meta.sign)}
                    </span>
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
        <Button variant="secondary" busy={loadingMore} onClick={() => void loadMore()}>
          Carregar mais
        </Button>
      )}
    </div>
  );
}
