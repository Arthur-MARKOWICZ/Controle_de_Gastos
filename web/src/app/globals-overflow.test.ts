import { readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

const globals = readFileSync(join(process.cwd(), "src/app/globals.css"), "utf8");

describe("overflow global", () => {
  it("html/body não usam overflow-x: hidden, que quebra o position: sticky da sidebar", () => {
    const rule = globals.match(/html,\s*body\s*\{[^}]*\}/)?.[0] ?? "";
    expect(rule).not.toMatch(/overflow-x:\s*hidden/);
    expect(rule).toMatch(/overflow-x:\s*clip/);
  });
});
