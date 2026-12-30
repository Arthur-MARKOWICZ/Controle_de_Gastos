package br.com.controlegastos.ledger.web;

import br.com.controlegastos.envelopes.domain.EnvelopeCurrency;
import br.com.controlegastos.shared.money.Money;
import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;

/** Leitura e escrita de dinheiro como {amount: "0.00", currency: "BRL"} (ADR-0006). */
final class MoneyJson {

    private MoneyJson() {
    }

    record Dto(@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^\\d{1,17}\\.\\d{2}$") String amount, @Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = "BRL") String currency) {
        static Dto of(Money money) {
            return new Dto(money.toPlainString(), money.currency());
        }
    }

    /** Valor na moeda da verba, que pode não ser BRL (ADR-0056). */
    record EnvelopeMoney(@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^\\d{1,17}\\.\\d{2}$") String amount, @Schema(requiredMode = Schema.RequiredMode.REQUIRED) EnvelopeCurrency currency) {
        static EnvelopeMoney of(Money money, EnvelopeCurrency currency) {
            return new EnvelopeMoney(money.toPlainString(), currency);
        }

        Money money() {
            return Money.brl(amount);
        }
    }

    /** Valor de lançamento; quem chama confere a moeda com a da verba. */
    static EnvelopeMoney requiredInEnvelopeCurrency(JsonNode body, String field) {
        if (!body.has(field) || !body.get(field).isObject()) throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        JsonNode node = body.get(field);
        if (!node.has("currency") || !node.get("currency").isString()) {
            throw new IllegalArgumentException("Money deve ter amount e currency");
        }
        return new EnvelopeMoney(decimal(node).toPlainString(), EnvelopeCurrency.parse(node.get("currency").asString()));
    }

    static Money required(JsonNode body, String field) {
        if (!body.has(field) || !body.get(field).isObject()) throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        return parse(body.get(field));
    }

    static Money optional(JsonNode body, String field) {
        if (body == null || !body.has(field) || body.get(field).isNull()) return null;
        if (!body.get(field).isObject()) throw new IllegalArgumentException("O campo " + field + " é inválido");
        return parse(body.get(field));
    }

    private static Money parse(JsonNode node) {
        if (!node.has("currency")) throw new IllegalArgumentException("Money deve ter amount e currency");
        if (!"BRL".equals(node.get("currency").asString())) throw new IllegalArgumentException("Moeda deve ser BRL");
        return decimal(node);
    }

    private static Money decimal(JsonNode node) {
        if (!node.has("amount") || !node.get("amount").isString()) {
            throw new IllegalArgumentException("Money deve ter amount e currency");
        }
        String amount = node.get("amount").asString();
        if (!amount.matches("^\\d{1,17}\\.\\d{2}$")) throw new IllegalArgumentException("Amount deve ter exatamente duas casas decimais");
        if (node.size() != 2) throw new IllegalArgumentException("Money deve ter apenas amount e currency");
        return Money.brl(amount);
    }
}
