import { expect, test } from "@playwright/test";
import {
  createLimitEnvelope, envelopeCard, openCardAction, registerExpense, setIncome, signUp, uniqueEmail, verifyEmail,
} from "./support";

test("compartilhamento e acerto entre duas contas, sem acesso de terceiro", async ({ page: owner, browser }, testInfo) => {
  // Contextos novos não herdam o perfil do projeto sozinhos (viewport móvel incluído).
  const newPage = async () => (await browser.newContext(testInfo.project.use)).newPage();
  const participant = await newPage();
  const stranger = await newPage();
  const participantEmail = uniqueEmail("participante");

  await signUp(participant, participantEmail);
  verifyEmail(participantEmail);
  await signUp(owner, uniqueEmail("dono"));
  await setIncome(owner, "5.000,00");
  await createLimitEnvelope(owner, "Casa", "1.000,00");
  await openCardAction(owner, "Casa", "Participantes de Casa");
  const invite = owner.getByRole("dialog", { name: "Participantes de Casa" });
  await invite.getByLabel("E-mail da pessoa (conta já verificada)").fill(participantEmail);
  await invite.getByRole("button", { name: "Convidar" }).click();
  await expect(invite.getByRole("listitem").filter({ hasText: participantEmail })).toBeVisible();

  await participant.reload();
  await registerExpense(participant, "Casa", "100,00", "Conta de luz");

  await owner.reload();
  await expect(envelopeCard(owner, "Casa")).toContainText(/R\$\s900,00 restantes/);
  await expect(owner.getByRole("region", { name: "Últimos lançamentos" })).toContainText("Conta de luz");

  // Divisão igualitária: o dono deve metade ao participante, que é o credor.
  await openCardAction(participant, "Casa", "Compartilhamento de Casa");
  const settlement = participant.getByRole("region", { name: "Acerto de contas" });
  await expect(settlement).toContainText(/deve R\$\s50,00 a Você/);
  await settlement.getByRole("button", { name: "Registrar recebimento" }).click();
  await expect(settlement.getByText("Tudo acertado neste período.")).toBeVisible();

  await signUp(stranger, uniqueEmail("terceiro"));
  await expect(stranger.getByText("Nenhuma verba neste mês")).toBeVisible();
  await expect(stranger.getByText("Casa", { exact: true })).toHaveCount(0);

  await participant.context().close();
  await stranger.context().close();
});
