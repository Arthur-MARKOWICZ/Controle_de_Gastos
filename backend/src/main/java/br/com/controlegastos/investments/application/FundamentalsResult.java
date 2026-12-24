package br.com.controlegastos.investments.application;

/** Resultado de uma consulta de fundamentos; nenhum carrega corpo nem credencial. */
public sealed interface FundamentalsResult {

    record Found(Fundamentals fundamentals) implements FundamentalsResult {
    }

    record NotFound() implements FundamentalsResult {
    }

    record RateLimited() implements FundamentalsResult {
    }

    record Rejected(int status) implements FundamentalsResult {
    }

    record Unavailable(String code) implements FundamentalsResult {
    }
}
