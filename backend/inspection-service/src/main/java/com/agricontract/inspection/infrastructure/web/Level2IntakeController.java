package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.dto.StoredFile;
import com.agricontract.inspection.application.dto.Pending;
import com.agricontract.inspection.application.dto.Notice;
import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.usecase.ReviewLevel2Reports;
import com.agricontract.inspection.infrastructure.files.FileServiceClient;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/inspections/level2")
public class Level2IntakeController {
    private final ReviewLevel2Reports workflow;
    private final Level2ReviewRequestParser parser = new Level2ReviewRequestParser();
    public Level2IntakeController(ReviewLevel2Reports workflow) { this.workflow = workflow; }

    @PostMapping("/commissions/{commissionId}/case-id")
    public Map<String,Object> confirmLevel2CommissionCaseId(@PathVariable String commissionId,
            @RequestHeader("Idempotency-Key") String key, @RequestBody String body) {
        var c = workflow.confirmCase(commissionId, key, parser.caseId(body));
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("commissionId", c.commissionId()); result.put("contractId", c.contractId());
        result.put("milestoneId", c.milestoneId()); result.put("org", c.org()); result.put("status", c.status());
        result.put("requestedAt", c.requestedAt()); result.put("reportDueAt", c.reportDueAt()); result.put("caseId", c.caseId());
        return result;
    }
    @GetMapping("/email-notices")
    public List<Notice> listLevel2EmailNotices(@RequestParam(defaultValue="false") boolean handled) { return workflow.notices(handled); }
    @GetMapping("/reports")
    public List<Pending> listPendingLevel2Reports() { return workflow.pending(); }
    @PostMapping("/reports/{reportId}/review") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reviewLevel2Report(@PathVariable String reportId, @RequestHeader("Idempotency-Key") String key, @RequestBody String body) {
        workflow.review(reportId, key, parser.review(body));
    }
    @PostMapping("/commissions/{commissionId}/manual-report-files") @ResponseStatus(HttpStatus.ACCEPTED)
    public StoredFile uploadLevel2ManualReportFile(@PathVariable String commissionId, HttpServletRequest request) throws IOException {
        String key = header(request, "Idempotency-Key"), type = header(request, "Content-Type"), length = header(request, "Content-Length");
        if (type != null) {
            try {
                var media = org.springframework.http.MediaType.parseMediaType(type);
                type = (media.getType() + "/" + media.getSubtype()).toLowerCase(Locale.ROOT);
            } catch (org.springframework.http.InvalidMediaTypeException invalid) { throw new Level2IntakeException(400, "VALIDATION_ERROR"); }
        }
        if (request.getHeader("Transfer-Encoding") != null || length == null || !length.matches("[0-9]{1,12}"))
            throw new Level2IntakeException(400, "VALIDATION_ERROR");
        try {
            return workflow.upload(commissionId, key, type, Long.parseLong(length), request.getInputStream());
        } catch (FileServiceClient.InvalidUpload invalid) { throw new Level2IntakeException(400, "VALIDATION_ERROR"); }
        catch (FileServiceClient.Unavailable unavailable) { throw new Level2IntakeException(503, "DEPENDENCY_UNAVAILABLE"); }
    }
    @PostMapping("/commissions/{commissionId}/manual-reports") @ResponseStatus(HttpStatus.CREATED)
    public void submitLevel2ManualReport(@PathVariable String commissionId, @RequestHeader("Idempotency-Key") String key, @RequestBody String body) {
        try { workflow.submit(commissionId, key, parser.manual(body)); }
        catch (FileServiceClient.Unavailable unavailable) { throw new Level2IntakeException(503, "DEPENDENCY_UNAVAILABLE"); }
    }
    private static String header(HttpServletRequest request, String name) {
        var values = Collections.list(request.getHeaders(name));
        return values.size() == 1 ? values.getFirst() : null;
    }
}
