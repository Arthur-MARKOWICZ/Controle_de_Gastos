import { describe, expect, it } from "vitest";
import type { TimelineItemDTO } from "../../lib/api";
import { countLabel, dayTotal, groupByDay, hasDisclosure, monthOf, parseTypes, signedBRL, toggleType, toHistoryItem, TYPE_META } from "./timeline";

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

describe("hasDisclosure", () => {
  it.each([
    ["EXPENSE", true],
    ["RECURRING_CONFIRMED", true],
    ["EXPENSE_EDITED", true],
    ["INCOME", false],
    ["MONTH_CLOSING", false],
    ["EXPENSE_DELETED", false],
  ] as const)("%s -> %s", (type, expected) => {
    expect(hasDisclosure(type)).toBe(expected);
  });
});

describe("monthOf", () => {
  it("extrai AAAA-MM de occurredAt", () => {
    expect(monthOf("2026-11-20")).toBe("2026-11");
  });
});

describe("toHistoryItem", () => {
  const envelope = { id: "env-1", name: "Alimentação", purpose: "LIMIT" as const, role: "OWNER" as const };
  const expense = item({ id: "e1", type: "EXPENSE", occurredAt: "2026-11-20", amount: money("86.40"), description: "Mercado", envelopeId: "env-1", authorId: "u1" });

  it("monta o item com verba, valor e descrição", () => {
    expect(toHistoryItem(expense, envelope)).toEqual({
      entry: {
        id: "e1",
        envelopeId: "env-1",
        kind: "EXPENSE",
        amount: money("86.40"),
        occurredAt: "2026-11-20",
        description: "Mercado",
        authorId: "u1",
        createdAt: "2026-12-09T10:00:00Z",
      },
      envelopeName: "Alimentação",
      purpose: "LIMIT",
      role: "OWNER",
    });
  });

  it("usa entryId quando presente e devolve null sem verba, valor ou id de gasto", () => {
    expect(toHistoryItem({ ...expense, entryId: "orig" }, envelope)?.entry.id).toBe("orig");
    expect(toHistoryItem(expense, undefined)).toBeNull();
    expect(toHistoryItem({ ...expense, amount: undefined }, envelope)).toBeNull();
    expect(toHistoryItem({ ...expense, type: "RECURRING_CONFIRMED" }, envelope)).toBeNull();
    expect(toHistoryItem({ ...expense, type: "EXPENSE_EDITED", entryId: "orig" }, envelope)?.entry.id).toBe("orig");
  });
});
