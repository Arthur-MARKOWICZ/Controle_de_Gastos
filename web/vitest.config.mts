import { configDefaults, defineConfig } from "vitest/config";
import react from "@vitejs/plugin-react";

export default defineConfig({
  plugins: [react()],
  resolve: {
    tsconfigPaths: true,
  },
  test: {
    environment: "jsdom",
    // As jornadas em e2e/ são do Playwright.
    exclude: [...configDefaults.exclude, "e2e/**"],
    // Cobertura (ADR-0030): limites na linha de base, só sobem.
    coverage: {
      provider: "v8",
      reporter: ["text-summary", "html", "lcov"],
      include: ["src/**/*.{ts,tsx}"],
      exclude: ["src/**/*.test.{ts,tsx}", "src/app/**/layout.tsx", "src/**/*.d.ts"],
      thresholds: { lines: 75, branches: 75 },
    },
  },
});
