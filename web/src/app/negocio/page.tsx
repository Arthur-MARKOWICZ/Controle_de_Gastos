"use client";

import { useMemo } from "react";
import { useAuth } from "../../auth/auth-context";
import { ProtectedPage } from "../../auth/ProtectedPage";
import { AppShell } from "../../components/AppShell/AppShell";
import { BusinessPage } from "../../components/BusinessPage/BusinessPage";
import { createApiClient } from "../../lib/api";

function Business({ email, onLogout }: { email: string; onLogout(): void }) {
  const { client } = useAuth();
  const api = useMemo(() => createApiClient(client), [client]);
  return (
    <AppShell current="business" email={email} onLogout={onLogout}>
      <BusinessPage api={api} />
    </AppShell>
  );
}

export default function BusinessRoute() {
  return (
    <ProtectedPage>
      {(user, auth) => <Business email={user.email} onLogout={() => void auth.logout()} />}
    </ProtectedPage>
  );
}
