"use client";

import { useEffect } from "react";
import { ProtectedPage } from "../../auth/ProtectedPage";
import { VerifyEmail, VERIFICATION_TOKEN_KEY } from "../../components/EmailVerification/VerifyEmail";

export default function VerifyEmailPage() {
  useEffect(() => {
    // O token vem no fragmento, que não chega ao servidor; sai da barra assim que é guardado.
    const token = new URLSearchParams(window.location.hash.slice(1)).get("token");
    if (!token) return;
    sessionStorage.setItem(VERIFICATION_TOKEN_KEY, token);
    window.history.replaceState(null, "", "/verificar-email");
  }, []);

  return <ProtectedPage>{(user, auth) => <VerifyEmail client={auth.client} user={user} />}</ProtectedPage>;
}
