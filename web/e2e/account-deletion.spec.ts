import { expect, test } from "@playwright/test";
import { login, PASSWORD, signUp, uniqueEmail } from "./support";

test("conta excluída encerra a sessão e não entra mais", async ({ page }) => {
  const email = uniqueEmail("exclusao");
  await signUp(page, email);
  await page.goto("/configuracoes");

  await page.getByRole("button", { name: "Excluir minha conta" }).click();
  await page.getByLabel("Digite EXCLUIR para confirmar").fill("EXCLUIR");
  await page.getByLabel("Senha atual").fill(PASSWORD);
  await page.getByRole("button", { name: "Excluir definitivamente" }).click();

  await expect(page.getByRole("heading", { name: "Entre na sua conta" })).toBeVisible();
  await login(page, email);
  await expect(page.getByText("Não foi possível entrar com os dados informados.")).toBeVisible();
  await expect(page.getByRole("heading", { name: "Visão geral" })).toHaveCount(0);
});
