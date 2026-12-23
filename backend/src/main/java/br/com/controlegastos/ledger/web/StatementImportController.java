package br.com.controlegastos.ledger.web;

import br.com.controlegastos.ledger.application.StatementImportService;
import br.com.controlegastos.ledger.application.StatementSource;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/imports")
class StatementImportController {

    private final StatementImportService imports;

    StatementImportController(StatementImportService imports) {
        this.imports = imports;
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    PreviewResponse preview(@RequestPart("file") MultipartFile file,
                            @RequestParam("source") StatementSource source) throws IOException {
        return new PreviewResponse(imports.preview(file.getBytes(), source).stream().map(preview -> {
            var line = preview.line();
            return new PreviewLineResponse(line.fingerprint(), line.occurredAt(),
                    line.amount() == null ? null : line.amount().toPlainString(), line.description(),
                    preview.envelopeId(), preview.status().name(), line.rejectionReason());
        }).toList());
    }

    @PostMapping
    StatementImportService.ImportResult confirmImport(@RequestBody ConfirmRequest request) {
        return imports.confirm(request.lines());
    }

    /** Duas confirmações ao mesmo tempo: o índice único derruba a segunda transação. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail concurrentImport() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Estas transações estão sendo importadas. Envie o arquivo novamente para conferir.");
        problem.setTitle("Importação concorrente");
        problem.setProperty("code", "IMPORT_CONFLICT");
        return problem;
    }

    record ConfirmRequest(List<StatementImportService.ConfirmLine> lines) { }

    record PreviewResponse(List<PreviewLineResponse> lines) { }

    record PreviewLineResponse(
            String fingerprint,
            @Schema(nullable = true) LocalDate occurredAt,
            @Schema(nullable = true, pattern = "^\\d{1,17}\\.\\d{2}$") String amount,
            String description,
            UUID envelopeId,
            @Schema(allowableValues = {"NEW", "ALREADY_IMPORTED", "POSSIBLE_DUPLICATE", "IGNORED", "REJECTED"}) String status,
            @Schema(nullable = true) String reason) { }
}
