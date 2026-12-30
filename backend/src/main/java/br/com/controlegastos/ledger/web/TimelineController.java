package br.com.controlegastos.ledger.web;

import br.com.controlegastos.ledger.application.TimelineService;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class TimelineController {

    private final TimelineService timeline;

    TimelineController(TimelineService timeline) {
        this.timeline = timeline;
    }

    @GetMapping("/timeline")
    TimelinePageResponse timeline(
            @RequestParam String from,
            @RequestParam String to,
            @RequestParam(required = false) String types,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String author,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int size) {
        TimelineService.TimelinePage page = timeline.timeline(parseDate(from), parseDate(to), types, q, author, cursor, size);
        return new TimelinePageResponse(page.items().stream().map(TimelineItemResponse::from).toList(), page.nextCursor(),
                TimelineTotalsResponse.from(page.totals()));
    }

    private static LocalDate parseDate(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Data inválida, use YYYY-MM-DD");
        }
    }

    record TimelineItemResponse(UUID id, String type, String occurredAt, Instant createdAt, @JsonInclude(JsonInclude.Include.NON_NULL) @Schema(description = "Ausente em MONTH_CLOSING") MoneyJson.EnvelopeMoney amount,
                                @Schema(nullable = true) String description, UUID envelopeId, UUID authorId,
                                @Schema(nullable = true) UUID entryId, @Schema(nullable = true) String summary) {
        static TimelineItemResponse from(TimelineService.TimelineEvent e) {
            return new TimelineItemResponse(e.id(), e.type().name(), e.occurredAt().toString(), e.createdAt(),
                    e.amount() == null ? null : MoneyJson.EnvelopeMoney.of(e.amount(), e.currency()), e.description(), e.envelopeId(),
                    e.authorId(), e.entryId(), e.summary());
        }
    }

    record TimelineTotalsResponse(MoneyJson.Dto income, MoneyJson.Dto expenses, MoneyJson.Dto balance,
                                  List<MoneyJson.EnvelopeMoney> foreignExpenses) {
        static TimelineTotalsResponse from(TimelineService.TimelineTotals t) {
            return t == null ? null : new TimelineTotalsResponse(MoneyJson.Dto.of(t.income()), MoneyJson.Dto.of(t.expenses()),
                    MoneyJson.Dto.of(t.balance()), t.foreignExpenses().stream()
                            .map(total -> MoneyJson.EnvelopeMoney.of(total.amount(), total.currency())).toList());
        }
    }

    record TimelinePageResponse(List<TimelineItemResponse> items, String nextCursor,
                                @Schema(description = "Nulo quando há cursor; só vem na primeira página (sem cursor)") TimelineTotalsResponse totals) { }
}
