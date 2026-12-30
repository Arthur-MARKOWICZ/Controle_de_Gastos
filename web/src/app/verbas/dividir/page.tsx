"use client";

import { ProtectedPage } from "../../../auth/ProtectedPage";
import { BudgetSplitPage } from "../../../components/BudgetSplitPage/BudgetSplitPage";

export default function DividirRendaRoute() {
  return (
    <ProtectedPage>
      {(user, auth) => <BudgetSplitPage email={user.email} onLogout={() => void auth.logout()} />}
    </ProtectedPage>
  );
}
