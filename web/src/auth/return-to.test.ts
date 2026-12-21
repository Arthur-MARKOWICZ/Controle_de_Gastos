import { afterEach, describe, expect, it } from "vitest";
import { rememberReturnTo, takeReturnTo } from "./return-to";

afterEach(() => sessionStorage.clear());

describe("return-to", () => {
  it("guarda a rota de agentes com o código e a devolve uma única vez", () => {
    rememberReturnTo({ pathname: "/conta/agentes", search: "?codigo=ABCD-2345" });

    expect(takeReturnTo()).toBe("/conta/agentes?codigo=ABCD-2345");
    expect(takeReturnTo()).toBeNull();
  });

  it("ignora qualquer outra rota", () => {
    rememberReturnTo({ pathname: "/verbas", search: "" });

    expect(takeReturnTo()).toBeNull();
  });

  it("descarta valor adulterado que não aponta para a rota de agentes", () => {
    sessionStorage.setItem("controle-gastos-return-to", "https://evil.example/conta/agentes");

    expect(takeReturnTo()).toBeNull();
  });
});
