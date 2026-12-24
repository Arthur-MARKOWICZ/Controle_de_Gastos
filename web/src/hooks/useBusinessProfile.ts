"use client";

import { useEffect, useState } from "react";
import { useAuth } from "../auth/auth-context";
import { createApiClient, type BusinessProfileDTO } from "../lib/api";

/** Perfil ativo do titular; nulo sem perfil ou se a consulta falhar (as telas ficam como antes). */
export function useBusinessProfile() {
  const { client } = useAuth();
  const [profile, setProfile] = useState<BusinessProfileDTO | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void Promise.resolve()
        .then(() => createApiClient(client).getBusinessProfile())
        .then((loaded) => setProfile(loaded ?? null))
        .catch(() => setProfile(null))
        .finally(() => setLoading(false));
    }, 0);
    return () => window.clearTimeout(timer);
  }, [client]);

  return { profile, loading };
}
