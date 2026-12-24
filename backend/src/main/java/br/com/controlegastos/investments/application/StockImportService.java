package br.com.controlegastos.investments.application;

import br.com.controlegastos.identity.application.AuthenticationService;
import br.com.controlegastos.investments.domain.StockLot;
import br.com.controlegastos.investments.infrastructure.StockLotRepository;
import br.com.controlegastos.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

/** Importação de lotes por planilha (ADR-0049). O arquivo só existe em memória e nada dele vai para log. */
@Service
public class StockImportService {

    private static final long MAX_FILE_BYTES = 512 * 1024;
    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    private final StockLotRepository lots;
    private final AuthenticationService authentication;
    private final Clock clock;

    StockImportService(StockLotRepository lots, AuthenticationService authentication, Clock clock) {
        this.lots = lots;
        this.authentication = authentication;
        this.clock = clock;
    }

    public enum Status { NEW, DUPLICATE, REJECTED }

    /** {@code command} é nulo e {@code reason} preenchido só em linha rejeitada. */
    public record PreviewLine(int row, Status status, String reason, StockLotService.Command command) { }

    /** {@code matchOnly}: conta para o casamento de duplicados e nunca é criada. */
    public record ConfirmLine(StockLotService.Command command, boolean acceptDuplicate, boolean matchOnly) { }

    public record StockImportResult(int created, int skipped) { }

    public byte[] template() {
        return StockImportSheet.template();
    }

    /** Não grava nada. */
    @Transactional(readOnly = true)
    public List<PreviewLine> preview(byte[] content) {
        if (content.length > MAX_FILE_BYTES) throw new MaxUploadSizeExceededException(MAX_FILE_BYTES);
        UUID userId = authentication.currentUserId();
        List<StockImportSheet.Line> parsed = StockImportSheet.parse(content, command -> lot(userId, command));
        Map<Purchase, Long> existing = existing(userId);
        return parsed.stream().map(line -> {
            Status status = line.command() == null ? Status.REJECTED
                    : consume(existing, Purchase.of(line.command())) ? Status.DUPLICATE : Status.NEW;
            return new PreviewLine(line.row(), status, line.reason(), line.command());
        }).toList();
    }

    /** Atômica: qualquer linha inválida desfaz tudo. */
    @Transactional
    public StockImportResult confirm(List<ConfirmLine> lines) {
        if (lines.size() > StockImportSheet.MAX_LINES) {
            throw new StockImportException(StockImportSheet.TOO_MANY_LINES);
        }
        UUID userId = authentication.currentUserId();
        // Serializa as confirmações do titular: o clique duplo conta os duplicados já gravados.
        lots.lockImport("stock-import:" + userId);
        Map<Purchase, Long> existing = existing(userId);
        // Aceitas e só de casamento consomem o lote existente antes das demais, em qualquer ordem de chegada.
        List<ConfirmLine> ordered = lines.stream()
                .sorted(Comparator.comparing((ConfirmLine line) -> line.acceptDuplicate() || line.matchOnly())
                        .reversed())
                .toList();
        List<StockLot> created = new ArrayList<>();
        for (ConfirmLine line : ordered) {
            StockLot lot = lot(userId, line.command());
            boolean duplicate = consume(existing, Purchase.of(line.command()));
            if (!line.matchOnly() && (!duplicate || line.acceptDuplicate())) created.add(lot);
        }
        lots.saveAll(created);
        long requested = lines.stream().filter(line -> !line.matchOnly()).count();
        return new StockImportResult(created.size(), (int) requested - created.size());
    }

    private StockLot lot(UUID userId, StockLotService.Command command) {
        LocalDate today = LocalDate.now(clock.withZone(SAO_PAULO));
        return StockLot.register(userId, command.ticker(), command.quantity(), command.unitPrice(),
                command.purchaseDate(), today, clock.instant()).as(command.assetType());
    }

    private Map<Purchase, Long> existing(UUID userId) {
        return lots.findListing(userId).stream().collect(Collectors.groupingBy(
                lot -> new Purchase(lot.ticker(), lot.quantity(), lot.unitPrice(), lot.purchaseDate()),
                Collectors.counting()));
    }

    /** Cada lote existente marca no máximo uma linha. */
    private static boolean consume(Map<Purchase, Long> existing, Purchase purchase) {
        Long left = existing.get(purchase);
        if (left == null || left == 0) return false;
        existing.put(purchase, left - 1);
        return true;
    }

    /** Chave de duplicado; o tipo do ativo fica de fora (issue #154). */
    private record Purchase(String ticker, long quantity, Money unitPrice, LocalDate date) {
        static Purchase of(StockLotService.Command command) {
            return new Purchase(command.ticker().value(), command.quantity(), command.unitPrice(),
                    command.purchaseDate());
        }
    }
}
