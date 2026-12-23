"use client";

import { ProtectedPage } from "../../../auth/ProtectedPage";
import { ImportPage } from "../../../components/ImportPage/ImportPage";

export default function ImportRoute() {
  return (
    <ProtectedPage>
      {(user, auth) => <ImportPage email={user.email} onLogout={() => void auth.logout()} />}
    </ProtectedPage>
  );
}
