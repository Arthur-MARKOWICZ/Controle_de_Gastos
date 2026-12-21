"use client";

import { Suspense } from "react";
import { useSearchParams } from "next/navigation";
import { ProtectedPage } from "../../../auth/ProtectedPage";
import { AgentsPage } from "../../../components/AgentsPage/AgentsPage";

function AgentsContent() {
  const code = useSearchParams().get("codigo");
  return (
    <ProtectedPage>
      {(user, auth) => (
        <AgentsPage client={auth.client} email={user.email} initialCode={code} onLogout={() => void auth.logout()} />
      )}
    </ProtectedPage>
  );
}

export default function AgentsRoute() {
  return (
    <Suspense fallback={<main aria-busy="true"><p role="status">Restaurando sua sessão…</p></main>}>
      <AgentsContent />
    </Suspense>
  );
}
