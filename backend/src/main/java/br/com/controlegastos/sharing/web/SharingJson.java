package br.com.controlegastos.sharing.web;

import br.com.controlegastos.shared.money.Money;
import tools.jackson.databind.JsonNode;

/** Valores decimais do compartilhamento trafegam como strings de duas casas (ADR-0006). */
final class SharingJson {

    private SharingJson() {
    }

    static Money optionalDecimal(JsonNode body, String field) {
        if (body == null || !body.has(field) || body.get(field).isNull()) return null;
        return decimal(body.get(field), field);
    }

    static Money requiredDecimal(JsonNode body, String field) {
        if (body == null || !body.has(field)) throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        return decimal(body.get(field), field);
    }

    static String text(Money money) {
        return money == null ? null : money.toPlainString();
    }

    private static Money decimal(JsonNode node, String field) {
        if (!node.isString() || !node.asString().matches("^\\d{1,17}\\.\\d{2}$")) {
            throw new IllegalArgumentException("O campo " + field + " deve ser um decimal com duas casas");
        }
        return Money.brl(node.asString());
    }
}
