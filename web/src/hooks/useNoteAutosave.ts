"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import type { ApiClient } from "../lib/api";

export type NoteApi = Pick<ApiClient, "getUserNote" | "updateUserNote">;
export type NoteStatus = "idle" | "saving" | "saved" | "error";
export type NoteLoadState = "loading" | "ready" | "error";

export const NOTE_DEBOUNCE_MS = 800;

/** Carrega a nota e a grava sozinha depois que a pessoa para de digitar. */
export function useNoteAutosave(api: NoteApi) {
  const [text, setTextState] = useState("");
  const [status, setStatus] = useState<NoteStatus>("idle");
  const [loadState, setLoadState] = useState<NoteLoadState>("loading");

  const apiRef = useRef(api);
  useEffect(() => {
    apiRef.current = api;
  }, [api]);
  const latest = useRef("");
  const dirty = useRef(false);
  const editSeq = useRef(0);
  const timer = useRef<number | null>(null);

  const inFlight = useRef(false);
  const queued = useRef(false);
  const sendRef = useRef<() => void>(() => {});

  const send = useCallback(() => {
    if (timer.current !== null) window.clearTimeout(timer.current);
    timer.current = null;
    // Uma gravação por vez: a mais nova espera a atual e sai com o texto mais recente.
    if (inFlight.current) {
      queued.current = true;
      return;
    }
    inFlight.current = true;
    dirty.current = false;
    const seq = editSeq.current;
    setStatus("saving");
    apiRef.current
      .updateUserNote(latest.current)
      .then(() => {
        // Há edição mais nova: o salvamento dela decide o estado.
        if (seq === editSeq.current) setStatus("saved");
      })
      .catch(() => {
        if (seq !== editSeq.current) return;
        dirty.current = true;
        setStatus("error");
      })
      .finally(() => {
        inFlight.current = false;
        if (queued.current) {
          queued.current = false;
          sendRef.current();
        }
      });
  }, []);
  useEffect(() => {
    sendRef.current = send;
  }, [send]);

  const setText = useCallback(
    (value: string) => {
      latest.current = value;
      dirty.current = true;
      editSeq.current += 1;
      setTextState(value);
      setStatus("saving");
      if (timer.current !== null) window.clearTimeout(timer.current);
      timer.current = window.setTimeout(send, NOTE_DEBOUNCE_MS);
    },
    [send],
  );

  const reload = useCallback(() => {
    setLoadState("loading");
    apiRef.current
      .getUserNote()
      .then((note) => {
        // Se a pessoa já digitou, o que está na tela vale mais que o servidor.
        if (!dirty.current) {
          latest.current = note.text;
          setTextState(note.text);
        }
        setLoadState("ready");
      })
      .catch(() => setLoadState("error"));
  }, []);

  useEffect(() => {
    const first = window.setTimeout(reload, 0);
    return () => window.clearTimeout(first);
  }, [reload]);

  useEffect(() => {
    const flush = () => {
      if (dirty.current && timer.current !== null) send();
    };
    window.addEventListener("pagehide", flush);
    return () => {
      window.removeEventListener("pagehide", flush);
      flush();
    };
  }, [send]);

  return { text, setText, status, loadState, reload, retry: send };
}
