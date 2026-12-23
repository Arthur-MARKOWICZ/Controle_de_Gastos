"use client";

import { ProtectedPage } from "../../auth/ProtectedPage";
import { SubscriptionsPage } from "../../components/SubscriptionsPage/SubscriptionsPage";

export default function SubscriptionsRoute() {
  return (
    <ProtectedPage>
      {(user, auth) => <SubscriptionsPage email={user.email} onLogout={() => void auth.logout()} />}
    </ProtectedPage>
  );
}
