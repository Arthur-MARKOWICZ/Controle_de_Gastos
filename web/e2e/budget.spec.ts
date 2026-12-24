import { expect, test } from "@playwright/test";
import { createLimitEnvelope, envelopeCard, registerExpense, setIncome, signUp, uniqueEmail } from "./support";

test("renda, verba de limite e gasto atualizam saldo e ritmo", async ({ page }) => {
  await signUp(page, uniqueEmail("orcamento"));
  await setIncome(page, "5.000,00");
  await createLimitEnvelope(page, "Mercado", "1.000,00");

  await registerExpense(page, "Mercado", "100,00", "Feira");

  const card = envelopeCard(page, "Mercado");
  await expect(card).toContainText(/R\$\s900,00 restantes/);
  await expect(card).toContainText(/por dia até o fim do mês|Estouro projetado/);
});
