"use client";

import { useNoteAutosave, type NoteApi, type NoteStatus } from "../../hooks/useNoteAutosave";
import { Button } from "../ui/Button";
import styles from "./HomeNote.module.css";

export const NOTE_MAX_LENGTH = 2000;

const STATUS_TEXT: Record<NoteStatus, string> = {
  idle: "",
  saving: "Salvando…",
  saved: "Salvo",
  error: "Não foi possível salvar. O texto continua aqui.",
};

/** Anotação livre da pessoa na visão geral; a mesma nota aparece no Android. */
export function HomeNote({ client }: { client: NoteApi }) {
  const { text, setText, status, loadState, reload, retry } = useNoteAutosave(client);
  const remaining = NOTE_MAX_LENGTH - text.length;

  return (
    <section className={styles.panel} aria-labelledby="home-note-title">
      <div className={styles.header}>
        <h2 id="home-note-title">Anotações</h2>
        <p id="home-note-hint">Escreva o que quiser lembrar. Não guarde senhas aqui.</p>
      </div>
      {loadState === "error" ? (
        <p className={styles.error} role="alert">
          Não foi possível carregar as anotações.{" "}
          <Button variant="text" onClick={reload}>Tentar novamente</Button>
        </p>
      ) : (
        <>
          <textarea
            className={styles.field}
            aria-labelledby="home-note-title"
            aria-describedby="home-note-hint"
            rows={5}
            maxLength={NOTE_MAX_LENGTH}
            placeholder="Ex.: pagar o IPTU dia 10"
            value={text}
            disabled={loadState === "loading"}
            onChange={(event) => setText(event.target.value)}
          />
          <div className={styles.footer}>
            <span role="status" className={status === "error" ? styles.error : styles.status}>
              {STATUS_TEXT[status]}
              {status === "error" && (
                <>
                  {" "}
                  <Button variant="text" onClick={retry}>Tentar novamente</Button>
                </>
              )}
            </span>
            <span className={styles.counter}>
              {remaining === 0 ? "Limite de 2.000 caracteres atingido" : `${remaining} caracteres restantes`}
            </span>
          </div>
        </>
      )}
    </section>
  );
}
