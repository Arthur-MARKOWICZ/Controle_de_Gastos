package br.com.controlegastos.business.events;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

/** A competência não está marcada como paga e vence em {@code dueDate}. */
public record DasDue(UUID ownerId, YearMonth competence, LocalDate dueDate) {
}
