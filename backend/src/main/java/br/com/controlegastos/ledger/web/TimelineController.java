package br.com.controlegastos.ledger.web;

import br.com.controlegastos.ledger.application.TimelineService;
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
        return new TimelinePageResponse(page.items().stream().map(TimelineItemResponse::from).toList(), page.nextCursor());
    }

    private static LocalDate parseDate(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Data inválida, use YYYY-MM-DD");
        }
    }

    record TimelineItemResponse(UUID id, String type, String occurredAt, Instant createdAt, MoneyJson.Dto amount,
                                String description, UUID envelopeId, UUID authorId) {
        static TimelineItemResponse from(TimelineService.TimelineEvent e) {
            return new TimelineItemResponse(e.id(), e.type().name(), e.occurredAt().toString(), e.createdAt(),
                    MoneyJson.Dto.of(e.amount()), e.description(), e.envelopeId(), e.authorId());
        }
    }

    record TimelinePageResponse(List<TimelineItemResponse> items, String nextCursor) { }
}
