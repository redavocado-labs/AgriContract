package com.agricontract.escrow.infrastructure.web;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.dto.StatementLine;
import com.agricontract.escrow.application.usecase.ListParticipantStatementUseCase;
import com.agricontract.web.error.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MimeTypeUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class EscrowStatementController {

    public static final String PATH = "/api/v1/escrows/statements";

    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);
    private static final Duration MAX_RANGE = Duration.ofDays(366);
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String CSV_HEADER =
            "created_at,contract_id,milestone_id,entry_type,fund_type,direction,amount,remedy_decision_id\r\n";

    private final ListParticipantStatementUseCase statement;
    private final EscrowStatementPdf pdf;

    @GetMapping(path = PATH, produces = {"text/csv", MediaType.APPLICATION_PDF_VALUE})
    public ResponseEntity<byte[]> exportEscrowStatement(
            Principal caller,
            @RequestHeader HttpHeaders headers,
            @RequestParam String from,
            @RequestParam String to) {
        Instant start = parseBound("from", from);
        Instant end = parseBound("to", to);
        if (!start.isBefore(end) || Duration.between(start, end).compareTo(MAX_RANGE) > 0) {
            throw invalidRange("from must precede to by at most 366 days");
        }

        UUID participant = UUID.fromString(caller.getName());
        List<StatementLine> lines = statement.execute(participant, start, end);
        boolean asPdf = wantsPdf(headers.getAccept());
        String filename = "agricontract-statement-" + from + "-" + to + (asPdf ? ".pdf" : ".csv");
        return ResponseEntity.ok()
                .contentType(asPdf ? MediaType.APPLICATION_PDF : CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(asPdf ? pdf.render(participant, start, end, lines) : csv(lines));
    }

    /** The mapping already refused an Accept that takes neither; CSV is the default for a wildcard. */
    private static boolean wantsPdf(List<MediaType> accept) {
        List<MediaType> byPreference = new ArrayList<>(accept);
        MimeTypeUtils.sortBySpecificity(byPreference);
        for (MediaType type : byPreference) {
            if (type.isCompatibleWith(CSV)) {
                return false;
            }
            if (type.isCompatibleWith(MediaType.APPLICATION_PDF)) {
                return true;
            }
        }
        return false;
    }

    private static Instant parseBound(String name, String value) {
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException ex) {
            throw invalidRange(name + " must be an ISO-8601 date-time with an offset");
        }
    }

    private static ApiException invalidRange(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    private static byte[] csv(List<StatementLine> lines) {
        StringBuilder csv = new StringBuilder("\uFEFF").append(CSV_HEADER);
        for (StatementLine line : lines) {
            StatementLedgerEntry entry = line.entry();
            csv.append(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(entry.createdAt().atZone(VIETNAM))).append(',')
                    .append(entry.contractId()).append(',')
                    .append(Objects.toString(entry.milestoneId(), "")).append(',')
                    .append(entry.entryType()).append(',')
                    .append(entry.fundType()).append(',')
                    .append(line.direction()).append(',')
                    .append(entry.amount().setScale(2, RoundingMode.HALF_UP).toPlainString()).append(',')
                    .append(Objects.toString(entry.remedyDecisionId(), "")).append("\r\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }
}
