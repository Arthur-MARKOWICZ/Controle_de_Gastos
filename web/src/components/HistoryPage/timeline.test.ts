import { describe, expect, it } from "vitest";
import type { TimelineItemDTO } from "../../lib/api";
import { countLabel, dayTotal, groupByDay, parseTypes, signedBRL, toggleType, TYPE_META } from "./timeline";

function item(over: Partial<TimelineItemDTO> & Pick<TimelineItemDTO, "id" | "type">): TimelineItemDTO {
  return { occurredAt: "2026-12-09", createdAt: "2026-12-09T10:00:00Z", description: "x", ...over };
}
const money = (amount: string) => ({ amount, currency: "BRL" as const });
const norm = (s: string) => s.replace(/\s/g, " ");

describe("groupByDay", () => {
  it("preserva a ordem e junta o mesmo dia entre páginas", () => {
    const page1 = [item({ id: "a", type: "EXPENSE", occurredAt: "2026-12-09" }), item({ id: "b", type: "EXPENSE", occurredAt: "2026-12-08" })];
    const page2 = [item({ id: "c", type: "INCOME", occurredAt: "2026-12-08" }), item({ id: "d", type: "EXPENSE", occurredAt: "2026-12-07" })];

    const groups = groupByDay([...page1, ...page2]);

    expect(groups.map(([day, list]) => [day, list.map((i) => i.id)])).toEqual([
      ["2026-12-09", ["a"]],
      ["2026-12-08", ["b", "c"]],
      ["2026-12-07", ["d"]],
    ]);
  });
});

describe("dayTotal", () => {
  it("soma renda e subtrai gastos sem ponto flutuante", () => {
    const items = [
      item({ id: "1", type: "EXPENSE", amount: money("86.40") }),
      item({ id: "2", type: "EXPENSE", amount: money("34.50") }),
      item({ id: "3", type: "INCOME", amount: money("200.00") }),
    ];
    expect(norm(dayTotal(items))).toBe("+ R$ 79,10");
  });

  it("mostra traço quando só há auditoria", () => {
    expect(dayTotal([item({ id: "1", type: "EXPENSE_EDITED", amount: money("5.00") }), item({ id: "2", type: "MONTH_CLOSING" })])).toBe("—");
  });

  it("conta recorrência confirmada como saída", () => {
    expect(norm(dayTotal([item({ id: "1", type: "RECURRING_CONFIRMED", amount: money("119.90") })]))).toBe("− R$ 119,90");
  });
});

describe("signedBRL", () => {
  it("usa + e −", () => {
    expect(norm(signedBRL("1200.00", 1))).toBe("+ R$ 1.200,00");
    expect(norm(signedBRL("86.40", -1))).toBe("− R$ 86,40");
  });
});

describe("TYPE_META", () => {
  it("tem os seis rótulos da spec", () => {
    expect(Object.fromEntries(Object.entries(TYPE_META).map(([k, v]) => [k, v.label]))).toEqual({
      EXPENSE: "Gasto",
      INCOME: "Renda extra",
      RECURRING_CONFIRMED: "Recorrência confirmada",
      EXPENSE_EDITED: "Gasto editado",
      EXPENSE_DELETED: "Gasto excluído",
      MONTH_CLOSING: "Mês fechado",
    });
  });
});

describe("parseTypes", () => {
  it("descarta desconhecidos e duplicatas e usa a ordem canônica", () => {
    expect(parseTypes("FOO,INCOME")).toEqual(["INCOME"]);
    expect(parseTypes("INCOME,EXPENSE,INCOME")).toEqual(["EXPENSE", "INCOME"]);
    expect(parseTypes("FOO,BAR")).toEqual([]);
    expect(parseTypes(null)).toEqual([]);
  });
});

describe("toggleType", () => {
  it("adiciona, remove e devolve undefined quando esvazia", () => {
    expect(toggleType(["INCOME"], "EXPENSE")).toBe("EXPENSE,INCOME");
    expect(toggleType(["EXPENSE", "INCOME"], "EXPENSE")).toBe("INCOME");
    expect(toggleType(["EXPENSE"], "EXPENSE")).toBeUndefined();
  });
});

describe("countLabel", () => {
  it("usa singular e plural", () => {
    expect(countLabel(1)).toBe("1 evento");
    expect(countLabel(5)).toBe("5 eventos");
    expect(countLabel(0)).toBe("Nenhum evento encontrado");
  });
});
