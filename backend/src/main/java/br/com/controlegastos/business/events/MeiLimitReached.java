package br.com.controlegastos.business.events;

import java.util.UUID;

/** O faturamento do ano atingiu a faixa {@code threshold} (80 ou 100) do limite. */
public record MeiLimitReached(UUID ownerId, int year, int threshold) {
}
