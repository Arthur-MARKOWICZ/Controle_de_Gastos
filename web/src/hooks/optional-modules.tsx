"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from "react";
import { useAuth } from "../auth/auth-context";
import { createApiClient, type OptionalModulePreferencesDTO } from "../lib/api";

export const HIDDEN_MODULES: OptionalModulePreferencesDTO = {
  carteira: false,
  business: false,
  agents: false,
};

export type OptionalModulesContextValue = {
  modules: OptionalModulePreferencesDTO;
  loading: boolean;
  error: string | null;
  refresh(): void;
  save(next: OptionalModulePreferencesDTO): Promise<OptionalModulePreferencesDTO>;
};

const OptionalModulesContext = createContext<OptionalModulesContextValue>({
  modules: HIDDEN_MODULES,
  loading: false,
  error: null,
  refresh: () => undefined,
  save: async (next) => next,
});

export function OptionalModulesProvider({ children }: { children: React.ReactNode }) {
  const { client } = useAuth();
  const api = useMemo(() => createApiClient(client), [client]);
  const [modules, setModules] = useState<OptionalModulePreferencesDTO>(HIDDEN_MODULES);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const requestId = useRef(0);

  const load = useCallback(() => {
    const id = ++requestId.current;
    setLoading(true);
    setError(null);
    void Promise.resolve()
      .then(() => api.getOptionalModulePreferences())
      .then((loaded) => {
        if (id !== requestId.current) return;
        setModules({
          carteira: Boolean(loaded.carteira),
          business: Boolean(loaded.business),
          agents: Boolean(loaded.agents),
        });
      })
      .catch(() => {
        if (id !== requestId.current) return;
        setModules(HIDDEN_MODULES);
        setError("Não foi possível carregar os módulos.");
      })
      .finally(() => {
        if (id !== requestId.current) return;
        setLoading(false);
      });
  }, [api]);

  useEffect(() => {
    const timer = window.setTimeout(load, 0);
    return () => {
      requestId.current += 1;
      window.clearTimeout(timer);
    };
  }, [load]);

  const save = useCallback(async (next: OptionalModulePreferencesDTO) => {
    const saved = await api.updateOptionalModulePreferences(next);
    setModules({
      carteira: Boolean(saved.carteira),
      business: Boolean(saved.business),
      agents: Boolean(saved.agents),
    });
    return saved;
  }, [api]);

  const value = useMemo<OptionalModulesContextValue>(() => ({
    modules: loading ? HIDDEN_MODULES : modules,
    loading,
    error,
    refresh: load,
    save,
  }), [modules, loading, error, load, save]);

  return <OptionalModulesContext.Provider value={value}>{children}</OptionalModulesContext.Provider>;
}

export function useOptionalModules(): OptionalModulesContextValue {
  return useContext(OptionalModulesContext);
}
