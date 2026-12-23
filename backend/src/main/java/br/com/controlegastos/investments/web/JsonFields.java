package br.com.controlegastos.investments.web;

import br.com.controlegastos.shared.money.Money;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import tools.jackson.databind.JsonNode;

/** Leitura dos campos obrigatórios dos cadastros; tudo que falha vira 400. */
final class JsonFields {

    private JsonFields() {
    }

    static String string(JsonNode body, String field) {
        if (!body.has(field) || !body.get(field).isString()) {
            throw new IllegalArgumentException("O campo " + field + " é obrigatório");
        }
        return body.get(field).asString();
    }

    static LocalDate date(JsonNode body, String field) {
        try {
            return LocalDate.parse(string(body, field));
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("O campo " + field + " deve ser uma data ISO", exception);
        }
    }

    /** Campo opcional: ausente ou nulo vale {@code fallback}; texto fora do enum é recusado. */
    static <E extends Enum<E>> E choice(JsonNode body, String field, E fallback) {
        if (!body.has(field) || body.get(field).isNull()) return fallback;
        return Enum.valueOf(fallback.getDeclaringClass(), string(body, field));
    }

    static <E extends Enum<E>> E required(JsonNode body, String field, Class<E> type) {
        return Enum.valueOf(type, string(body, field));
    }

    static MoneyJson.Dto moneyOrNull(Money money) {
        return money == null ? null : MoneyJson.Dto.of(money);
    }
}
