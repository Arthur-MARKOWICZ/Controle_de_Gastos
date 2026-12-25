import { defineConfig, devices } from "@playwright/test";

// A stack (compose.yaml) é subida e derrubada por `make e2e`; aqui só se usa.
export default defineConfig({
  testDir: ".",
  workers: 1, // a limpeza de auth_attempt é global (ver support.ts)
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: [["list"], ["html", { outputFolder: "../playwright-report", open: "never" }]],
  outputDir: "../test-results",
  use: {
    // Precisa ser "localhost": é a origem aceita pela API e a do cookie de sessão.
    baseURL: "http://localhost:3000",
    locale: "pt-BR",
    timezoneId: "America/Sao_Paulo",
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
  },
  projects: [
    { name: "desktop", use: { ...devices["Desktop Chrome"] } },
    { name: "mobile", use: { ...devices["Pixel 7"] } },
  ],
});
