import type { AuthClient } from "../auth/auth-client";
import { createApiClient, type BusinessProfileDTO, type EnvelopeDTO } from "./api";

/** Ação "mover para Pessoal/Negócio"; ausente sem perfil ativo, e então o card não a mostra. */
export function contextChanger(client: AuthClient, profile: BusinessProfileDTO | null, refresh: () => unknown) {
  if (!profile) return undefined;
  return async (envelope: EnvelopeDTO) => {
    await createApiClient(client).updateEnvelope(envelope.id, {
      version: envelope.version,
      context: envelope.context === "BUSINESS" ? "PERSONAL" : "BUSINESS",
    });
    await refresh();
  };
}
