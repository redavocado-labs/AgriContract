package com.agricontract.audit.infrastructure.web;

import com.agricontract.audit.application.dto.AdminRecordsQuery;
import com.agricontract.audit.application.usecase.ReadAuditTrailUseCase;
import com.agricontract.audit.domain.model.SubjectType;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeParseException;
import java.time.OffsetDateTime;
import java.time.Instant;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * The evidence log API of hash-chain §4.6 (D97): /api/v1/audit/** for a contract's BUYER or SELLER (no fallback:
 * ADMIN uses /api/v1/admin/audit/**), /api/v1/admin/audit/** for ADMIN only. Params arrive as text so a malformed
 * value is the same 400 VALIDATION_ERROR as the other rule breaks.
 */
@RestController
@RequiredArgsConstructor
public class AuditTrailController {

    /** D166: the export holds the chain lock while it reads, so its range is limited. */
    private static final Duration MAX_EXPORT_RANGE = Duration.ofDays(31);

    private static final Pattern UUID =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final ReadAuditTrailUseCase trails;
    private final Clock clock;

    @GetMapping("/api/v1/audit/contracts/{contractId}/records")
    public AuditResponses.ContractAuditTrail partyRecords(@PathVariable String contractId,
            @RequestAttribute(GatewayIdentityFilter.VIEWER) GatewayIdentityFilter.Viewer viewer) {
        requireParty(viewer);
        return AuditResponses.ContractAuditTrail.of(trails.forParty(uuid(contractId), viewer.userId()));
    }

    @GetMapping("/api/v1/audit/contracts/{contractId}/verification")
    public AuditResponses.AuditChainVerification partyVerification(@PathVariable String contractId,
            @RequestAttribute(GatewayIdentityFilter.VIEWER) GatewayIdentityFilter.Viewer viewer) {
        requireParty(viewer);
        String id = uuid(contractId);
        return AuditResponses.AuditChainVerification.of(id, trails.verifyForParty(id, viewer.userId()), clock);
    }

    @GetMapping("/api/v1/admin/audit/contracts/{contractId}/records")
    public AuditResponses.AdminContractAuditTrail adminRecords(@PathVariable String contractId,
            @RequestAttribute(GatewayIdentityFilter.VIEWER) GatewayIdentityFilter.Viewer viewer) {
        requireAdmin(viewer);
        return AuditResponses.AdminContractAuditTrail.of(trails.forAdmin(uuid(contractId), viewer.userId()));
    }

    @GetMapping("/api/v1/admin/audit/contracts/{contractId}/verification")
    public AuditResponses.AuditChainVerification adminVerification(@PathVariable String contractId,
            @RequestAttribute(GatewayIdentityFilter.VIEWER) GatewayIdentityFilter.Viewer viewer) {
        requireAdmin(viewer);
        String id = uuid(contractId);
        return AuditResponses.AuditChainVerification.of(id, trails.verifyForAdmin(id), clock);
    }

    @GetMapping("/api/v1/admin/audit/records")
    public AuditResponses.AdminAuditRecordPage adminGlobal(@RequestParam(required = false) String subjectType,
            @RequestParam(required = false) String contractId, @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to,
            @RequestParam(required = false) String page, @RequestParam(required = false) String size,
            @RequestAttribute(GatewayIdentityFilter.VIEWER) GatewayIdentityFilter.Viewer viewer) {
        requireAdmin(viewer);
        int p = integer("page", page, 0, 0, Integer.MAX_VALUE / 100);
        int s = integer("size", size, 20, 1, 100);
        AdminRecordsQuery query = query(subjectType, contractId, eventType, from, to);
        return AuditResponses.AdminAuditRecordPage.of(trails.globalForAdmin(query, p, s, viewer.userId()));
    }

    /** exportAuditRecords (#857): the rows of the list above for the same filters, as a CSV download. */
    @GetMapping(path = "/api/v1/admin/audit/export", produces = "text/csv")
    public ResponseEntity<byte[]> adminExport(@RequestParam(required = false) String subjectType,
            @RequestParam(required = false) String contractId, @RequestParam(required = false) String eventType,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to,
            @RequestAttribute(GatewayIdentityFilter.VIEWER) GatewayIdentityFilter.Viewer viewer) {
        requireAdmin(viewer);
        if (from == null || to == null) {
            throw AuditApiException.invalid("from and to are required");
        }
        AdminRecordsQuery query = query(subjectType, contractId, eventType, from, to);
        if (instant("from", from).plus(MAX_EXPORT_RANGE).isBefore(instant("to", to))) {
            throw AuditApiException.invalid("from and to must span at most 31 days");
        }
        byte[] csv = AuditCsv.of(trails.exportForAdmin(query, viewer.userId()));
        String filename = "nhat-ky-bang-chung-" + from.substring(0, 10) + "_" + to.substring(0, 10) + ".csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .body(csv);
    }

    private static AdminRecordsQuery query(String subjectType, String contractId, String eventType, String from,
                                           String to) {
        SubjectType filter = null;
        if (subjectType != null) {
            try {
                filter = SubjectType.valueOf(subjectType);
            } catch (IllegalArgumentException e) {
                throw AuditApiException.invalid("subjectType must be one of "
                        + Arrays.toString(SubjectType.values()));
            }
        }
        if (eventType != null && (eventType.isBlank() || eventType.length() > 100)) {
            throw AuditApiException.invalid("eventType must be 1 to 100 characters");
        }
        Instant start = instant("from", from);
        Instant end = instant("to", to);
        if (start != null && end != null && !start.isBefore(end)) {
            throw AuditApiException.invalid("from must be before to");
        }
        return new AdminRecordsQuery(filter, contractId == null ? null : uuid(contractId), eventType, start, end);
    }

    @GetMapping("/api/v1/admin/audit/verification")
    public AuditResponses.AuditChainVerification adminGlobalVerification(
            @RequestAttribute(GatewayIdentityFilter.VIEWER) GatewayIdentityFilter.Viewer viewer) {
        requireAdmin(viewer);
        return AuditResponses.AuditChainVerification.of(null, trails.verifyGlobal(), clock);
    }

    private static void requireParty(GatewayIdentityFilter.Viewer viewer) {
        if (!viewer.has("BUYER") && !viewer.has("SELLER")) {
            throw AuditApiException.forbidden("Only a buyer or seller reads a contract's evidence log here");
        }
    }

    private static void requireAdmin(GatewayIdentityFilter.Viewer viewer) {
        if (!viewer.has("ADMIN")) {
            throw AuditApiException.forbidden("Only ADMIN reads the whole evidence log");
        }
    }

    private static Instant instant(String name, String value) {
        if (value == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException e) {
            throw AuditApiException.invalid(name + " must be an ISO-8601 date-time with an offset");
        }
    }

    static String uuid(String value) {
        if (value == null || !UUID.matcher(value).matches()) {
            throw AuditApiException.invalid("contractId is not a UUID");
        }
        return value.toLowerCase();
    }

    private static int integer(String name, String value, int fallback, int min, int max) {
        if (value == null) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < min || parsed > max) {
                throw AuditApiException.invalid(name + " is out of range");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw AuditApiException.invalid(name + " is not an integer");
        }
    }
}
