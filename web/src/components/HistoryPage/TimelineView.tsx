"use client";

import { useEffect, useMemo, useState } from "react";
import { useAuth } from "../../auth/auth-context";
import { createApiClient, type TimelineItemDTO } from "../../lib/api";
import { todaySaoPaulo } from "../../lib/dates";
import { formatBRL } from "../../lib/money";
import { Button } from "../ui/Button";
import { Notice } from "../ui/Notice";
import { dayHeading, dayTotal, groupByDay, signedBRL, TYPE_META } from "./timeline";
import styles from "./TimelineView.module.css";

type Props = { from: string; to: string };

type State = { items: TimelineItemDTO[]; nextCursor: string | null; status: "loading" | "ready" | "error" };

// A chave (from, to) remonta o estado interno: trocar o período recomeça do primeiro item.
export function TimelineView({ from, to }: Props) {
  return (
    <section aria-labelledby="timeline-titulo" className={styles.root}>
      <h2 id="timeline-titulo" className={styles.title}>
        Linha do tempo
      </h2>
      <TimelineFeed key={`${from}|${to}`} from={from} to={to} />
    </section>
  );
}

function TimelineFeed({ from, to }: Props) {
  const { client } = useAuth();
  const [state, setState] = useState<State>({ items: [], nextCursor: null, status: "loading" });
  const [attempt, setAttempt] = useState(0);
  const [loadingMore, setLoadingMore] = useState(false);
  const [moreError, setMoreError] = useState(false);
  const today = todaySaoPaulo();

  useEffect(() => {
    let cancelled = false; // descarta resposta atrasada
    createApiClient(client)
      .getTimeline(from, to, {})
      .then((result) => {
        if (!cancelled) setState({ items: result.items, nextCursor: result.nextCursor, status: "ready" });
      })
      .catch(() => {
        if (!cancelled) setState({ items: [], nextCursor: null, status: "error" });
      });
    return () => {
      cancelled = true;
    };
  }, [client, from, to, attempt]);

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
      const result = await createApiClient(client).getTimeline(from, to, { cursor: state.nextCursor });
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
    return <p className={styles.empty}>Nenhum evento no período selecionado.</p>;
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
