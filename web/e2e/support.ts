import { execFileSync } from "node:child_process";
import { randomUUID } from "node:crypto";
import path from "node:path";
import { expect, type Page } from "@playwright/test";

export const PASSWORD = "frase segura de teste";

export const uniqueEmail = (who: string) => `e2e-${who}-${randomUUID()}@example.com`;

/** Único ponto da suíte que conhece o esquema do banco. */
function sql(statement: string) {
  execFileSync(
    "docker",
    ["compose", "-p", "controle-gastos-e2e", "--env-file", "/dev/null", "exec", "-T", "postgres",
      "psql", "-U", "controle_gastos", "-d", "controle_gastos", "-v", "ON_ERROR_STOP=1", "-c", statement],
    { cwd: path.resolve(__dirname, "../.."), stdio: "pipe" },
  );
}

/** `email` vem sempre de uniqueEmail(), por isso pode ser interpolado. */
export function verifyEmail(email: string) {
  sql(`UPDATE user_account SET email_verified_at = now() WHERE email_normalized = '${email}'`);
}

export async function register(page: Page, email: string) {
  sql("DELETE FROM auth_attempt"); // limite de 5 cadastros por IP a cada 15 minutos
  await page.goto("/");
  await page.getByRole("button", { name: "Criar conta", exact: true }).click();
  await page.getByLabel("E-mail", { exact: true }).fill(email);
  await page.getByLabel("Senha", { exact: true }).fill(PASSWORD);
  await page.getByRole("button", { name: "Concluir cadastro" }).click();
  await expect(page.getByText("Cadastro recebido")).toBeVisible();
}

export async function login(page: Page, email: string, password = PASSWORD) {
  await page.getByLabel("E-mail", { exact: true }).fill(email);
  await page.getByLabel("Senha", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Entrar com segurança" }).click();
}

export async function expectLoggedIn(page: Page) {
  await expect(page.getByRole("heading", { level: 1, name: "Visão geral" })).toBeVisible();
}

export async function signUp(page: Page, email: string) {
  await register(page, email);
  await login(page, email);
  await expectLoggedIn(page);
}

export async function setIncome(page: Page, amount: string) {
  await page.getByRole("button", { name: "Configurar renda" }).click();
  const dialog = page.getByRole("dialog", { name: "Renda mensal" });
  await dialog.getByLabel("Valor da renda (BRL)").fill(amount);
  await dialog.getByRole("button", { name: "Salvar renda" }).click();
  // A mensagem aparece no painel e no aviso flutuante; basta o aviso.
  await expect(page.getByRole("region", { name: "Notificações" }).getByText("Renda salva com sucesso")).toBeVisible();
}

export async function createLimitEnvelope(page: Page, name: string, amount: string) {
  await page.getByRole("main").getByRole("button", { name: "Nova verba", exact: true }).click();
  const dialog = page.getByRole("dialog", { name: "Nova verba" });
  await dialog.getByLabel("Nome da verba").fill(name);
  await dialog.getByLabel("Natureza").selectOption("LIMIT");
  await dialog.getByLabel("Valor-base (BRL)").fill(amount);
  await dialog.getByRole("button", { name: "Criar verba" }).click();
  await expect(envelopeCard(page, name)).toBeVisible();
}

export function envelopeCard(page: Page, name: string) {
  return page.getByRole("listitem").filter({ has: page.getByRole("heading", { level: 3, name, exact: true }) });
}

export async function registerExpense(page: Page, envelope: string, amount: string, description: string) {
  await page.getByRole("button", { name: `Registrar gasto em ${envelope}` }).click();
  const dialog = page.getByRole("dialog", { name: `Registrar gasto em ${envelope}` });
  await dialog.getByLabel("Valor (BRL)").fill(amount);
  await dialog.getByLabel("Descrição (opcional)").fill(description);
  await dialog.getByRole("button", { name: "Registrar gasto" }).click();
  await expect(dialog).toBeHidden();
}

export async function openCardAction(page: Page, envelope: string, action: string) {
  await page.getByRole("button", { name: `Mais ações de ${envelope}` }).click();
  await page.getByRole("menuitem", { name: action }).click();
}
