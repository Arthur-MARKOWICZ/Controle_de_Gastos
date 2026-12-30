import { expect, test } from "@playwright/test";
import { envelopeCard, openCardAction, signUp, uniqueEmail, verifyEmail } from "./support";

test("viagem em euro: criar, convidar, passar do planejado, acertar e conferir o histórico", async ({ page: owner, browser }, testInfo) => {
  const participant = await (await browser.newContext(testInfo.project.use)).newPage();
  const participantEmail = uniqueEmail("viajante");
  await signUp(participant, participantEmail);
  verifyEmail(participantEmail);
  await signUp(owner, uniqueEmail("organizador"));

  // Sem renda cadastrada: a viagem não depende dela.
  await owner.goto("/verbas");
  await owner.getByRole("button", { name: /(Criar|Nova) viagem/ }).click();
  const form = owner.getByRole("dialog", { name: /Nova viagem/ });
  await form.getByLabel(/^Nome/).fill("Europa");
  await form.getByLabel(/^Moeda/).selectOption("EUR");
  await form.getByLabel(/planejado/i).fill("100,00");
  await form.getByRole("button", { name: /^Criar/ }).click();
  await expect(envelopeCard(owner, "Europa")).toBeVisible();

  await openCardAction(owner, "Europa", "Participantes de Europa");
  const invite = owner.getByRole("dialog", { name: "Participantes de Europa" });
  await invite.getByLabel("E-mail da pessoa (conta já verificada)").fill(participantEmail);
  await invite.getByRole("button", { name: "Convidar" }).click();
  await expect(invite.getByRole("listitem").filter({ hasText: participantEmail })).toBeVisible();

  await participant.goto("/verbas");
  await participant.getByRole("button", { name: "Registrar gasto em Europa" }).click();
  const expense = participant.getByRole("dialog", { name: "Registrar gasto em Europa" });
  await expense.getByLabel(/^Valor/).fill("120,00");
  await expense.getByLabel("Descrição (opcional)").fill("Museu");
  await expense.getByRole("button", { name: "Registrar gasto" }).click();
  await expect(expense).toBeHidden();
  await expect(envelopeCard(participant, "Europa")).toContainText(/Passou €\s20,00 do planejado/);

  await openCardAction(participant, "Europa", "Compartilhamento de Europa");
  const settlement = participant.getByRole("region", { name: "Acerto de contas" });
  await expect(settlement).toContainText(/deve €\s60,00 a Você/);
  await settlement.getByRole("button", { name: "Registrar recebimento" }).click();
  await expect(settlement.getByText(/Tudo acertado/)).toBeVisible();

  await owner.goto("/historico");
  await expect(owner.getByRole("main")).toContainText("Museu");
  await expect(owner.getByRole("main")).toContainText(/€\s120,00/);
  await expect(owner.getByRole("main")).not.toContainText(/R\$\s120,00/);

  await participant.context().close();
});
