import { expect, test } from "@playwright/test";
import { expectLoggedIn, login, register, uniqueEmail } from "./support";

test("cadastro, login, saída e novo login", async ({ page }) => {
  const email = uniqueEmail("auth");
  await register(page, email);
  await login(page, email);
  await expectLoggedIn(page);

  await page.getByRole("button", { name: "Sair da conta" }).click();
  await expect(page.getByRole("heading", { name: "Entre na sua conta" })).toBeVisible();
  await login(page, email);

  await expectLoggedIn(page);
});

test("senha errada mostra erro e mantém fora da área autenticada", async ({ page }) => {
  const email = uniqueEmail("senha-errada");
  await register(page, email);

  await login(page, email, "outra frase que nao confere");

  await expect(page.getByText("Não foi possível entrar com os dados informados.")).toBeVisible();
  await expect(page.getByRole("heading", { name: "Entre na sua conta" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Visão geral" })).toHaveCount(0);
});
