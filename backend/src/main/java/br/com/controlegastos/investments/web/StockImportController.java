package br.com.controlegastos.investments.web;

import br.com.controlegastos.investments.application.StockImportException;
import br.com.controlegastos.investments.application.StockImportService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/investments/stocks/import")
class StockImportController {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final StockImportService imports;

    StockImportController(StockImportService imports) {
        this.imports = imports;
    }

    // Sem `produces`: o cliente Android envia Accept: application/json também em downloads.
    @GetMapping("/template")
    ResponseEntity<byte[]> stockImportTemplate() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("modelo-carteira.xlsx").build().toString())
                .contentType(MediaType.parseMediaType(XLSX))
                .body(imports.template());
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    StockImportPreviewResponse previewStockImport(@RequestPart("file") MultipartFile file) throws IOException {
        return new StockImportPreviewResponse(imports.preview(file.getBytes()).stream().map(StockImportPreviewLine::from).toList());
    }

    @PostMapping
    StockImportService.StockImportResult confirmStockImport(
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    content = @Content(schema = @Schema(implementation = StockImportConfirmBody.class)))
            @RequestBody JsonNode body) {
        if (!body.has("lines") || !body.get("lines").isArray()) {
            throw new IllegalArgumentException("O campo lines é obrigatório");
        }
        List<StockImportService.ConfirmLine> lines = new ArrayList<>();
        body.get("lines").forEach(line -> lines.add(confirmLine(line)));
        return imports.confirm(lines);
    }

    private static StockImportService.ConfirmLine confirmLine(JsonNode line) {
        return new StockImportService.ConfirmLine(StockLotController.command(line),
                flag(line, "acceptDuplicate"), flag(line, "matchOnly"));
    }

    private static boolean flag(JsonNode line, String field) {
        JsonNode value = line.get(field);
        if (value != null && !value.isBoolean()) {
            throw new IllegalArgumentException("O campo " + field + " deve ser booleano");
        }
        return value != null && value.asBoolean();
    }

    @ExceptionHandler(StockImportException.class)
    ProblemDetail invalidFile(StockImportException exception) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
        problem.setTitle("Arquivo inválido");
        problem.setProperty("code", "IMPORT_INVALID");
        return problem;
    }

    record StockImportConfirmBody(List<StockImportConfirmLine> lines) { }

    record StockImportConfirmLine(String ticker, long quantity, MoneyJson.Dto unitPrice, String purchaseDate,
                           @Schema(allowableValues = {"STOCK", "FII", "FIAGRO"}) String assetType, boolean acceptDuplicate,
                                  @Schema(description = "Só conta para o casamento de duplicados; nunca é criada")
                                  boolean matchOnly) { }

    record StockImportPreviewResponse(List<StockImportPreviewLine> lines) { }

    /** Linha rejeitada traz só a posição, a situação e o motivo. */
    record StockImportPreviewLine(
            int row,
            @Schema(allowableValues = {"NEW", "DUPLICATE", "REJECTED"}) String status,
            @Schema(nullable = true) String reason,
            @Schema(nullable = true) String ticker,
            @Schema(nullable = true) Long quantity,
            MoneyJson.Dto unitPrice,
            @Schema(nullable = true) String purchaseDate,
            @Schema(nullable = true, allowableValues = {"STOCK", "FII", "FIAGRO"}) String assetType) {

        static StockImportPreviewLine from(StockImportService.PreviewLine line) {
            var command = line.command();
            if (command == null) {
                return new StockImportPreviewLine(line.row(), line.status().name(), line.reason(),
                        null, null, null, null, null);
            }
            return new StockImportPreviewLine(line.row(), line.status().name(), null, command.ticker().value(),
                    command.quantity(), MoneyJson.Dto.of(command.unitPrice()), command.purchaseDate().toString(),
                    command.assetType().name());
        }
    }
}
