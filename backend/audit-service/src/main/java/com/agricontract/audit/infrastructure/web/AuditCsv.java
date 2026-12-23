package com.agricontract.audit.infrastructure.web;

import com.agricontract.audit.domain.model.AuditRecord;
import com.agricontract.audit.domain.model.CanonicalJson;
import com.agricontract.audit.domain.model.StoredAuditRecord;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * exportAuditRecords as RFC 4180 CSV, UTF-8 with a BOM so Excel reads the Vietnamese text. {@code content} is the
 * canonical JSON the record hash covers. An unreadable (tampered) row keeps its chain columns; the others are empty.
 */
final class AuditCsv {

    private static final String HEADER = "global_seq,record_id,created_at,occurred_at,subject_type,subject_id,"
            + "source_type,source_event_type,source_event_id,content,record_hash,prev_hash_subject,"
            + "prev_hash_global\r\n";

    private AuditCsv() {
    }

    static byte[] of(List<StoredAuditRecord> records) {
        StringBuilder csv = new StringBuilder("\uFEFF").append(HEADER);
        for (StoredAuditRecord r : records) {
            AuditRecord a = r.readable() ? r.record() : null;
            csv.append(row(Long.toString(r.globalSeq()), r.recordId(),
                    a == null ? null : a.createdAt().toString(), a == null ? null : a.occurredAt().toString(),
                    a == null ? null : a.subjectType().name(), a == null ? null : a.subjectId(),
                    a == null ? null : a.sourceType(), a == null ? null : a.sourceEventType(),
                    a == null ? null : a.sourceEventId(), a == null ? null : CanonicalJson.serialize(a.content()),
                    r.recordHash(), r.prevHashSubject(), r.prevHashGlobal()));
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String row(String... cells) {
        return Arrays.stream(cells).map(AuditCsv::quoted).collect(Collectors.joining(",", "", "\r\n"));
    }

    private static String quoted(String cell) {
        if (cell == null) {
            return "";
        }
        return cell.matches("(?s).*[\",\r\n].*") ? '"' + cell.replace("\"", "\"\"") + '"' : cell;
    }
}
