package com.agricontract.escrow.infrastructure.web;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.usecase.ListParticipantStatementUseCase;
import com.agricontract.web.error.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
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
            "created_at,contract_id,milestone_id,entry_type,fund_type,amount,remedy_decision_id\r\n";

    private final ListParticipantStatementUseCase statement;

    @GetMapping(path = PATH, produces = "text/csv")
    public ResponseEntity<byte[]> exportEscrowStatement(
            Principal caller,
            @RequestParam String from,
            @RequestParam String to) {
        Instant start = parseBound("from", from);
        Instant end = parseBound("to", to);
        if (!start.isBefore(end) || Duration.between(start, end).compareTo(MAX_RANGE) > 0) {
            throw invalidRange("from must precede to by at most 366 days");
        }

        List<StatementLedgerEntry> entries = statement.execute(UUID.fromString(caller.getName()), start, end);
        String filename = "agricontract-statement-" + from + "-" + to + ".csv";
        return ResponseEntity.ok()
                .contentType(CSV)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(csv(entries));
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

    private static byte[] csv(List<StatementLedgerEntry> entries) {
        StringBuilder csv = new StringBuilder("\uFEFF").append(CSV_HEADER);
        for (StatementLedgerEntry entry : entries) {
            csv.append(DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(entry.createdAt().atZone(VIETNAM))).append(',')
                    .append(entry.contractId()).append(',')
                    .append(Objects.toString(entry.milestoneId(), "")).append(',')
                    .append(entry.entryType()).append(',')
                    .append(entry.fundType()).append(',')
                    .append(entry.amount().setScale(2, RoundingMode.HALF_UP).toPlainString()).append(',')
                    .append(Objects.toString(entry.remedyDecisionId(), "")).append("\r\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }
}
