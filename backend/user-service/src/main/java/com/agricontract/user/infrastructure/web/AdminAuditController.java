package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.KycReadRow;
import com.agricontract.user.application.dto.RoleChangeRow;
import com.agricontract.user.application.usecase.ListKycReadsUseCase;
import com.agricontract.user.application.usecase.ListRoleChangesUseCase;
import com.agricontract.user.infrastructure.web.dto.AuditPageResponse;
import com.agricontract.user.infrastructure.web.dto.KycReadQueryRequest;
import com.agricontract.user.infrastructure.web.dto.RoleChangeQueryRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

// Audit reads of ADMIN (#911); the role is checked in SecurityConfig.
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminAuditController {

    private final ListRoleChangesUseCase listRoleChanges;
    private final ListKycReadsUseCase listKycReads;

    @GetMapping("/role-changes")
    public AuditPageResponse<RoleChangeRow> listRoleChanges(@ModelAttribute @Valid RoleChangeQueryRequest q) {
        return AuditPageResponse.from(listRoleChanges.execute(text(q.getTargetUserId()), q.getPage(), q.getSize()));
    }

    @GetMapping("/kyc-reads")
    public AuditPageResponse<KycReadRow> listKycReads(@ModelAttribute @Valid KycReadQueryRequest q) {
        return AuditPageResponse.from(listKycReads.execute(text(q.getActorId()), instant(q.getFrom()),
                instant(q.getTo()), q.getPage(), q.getSize()));
    }

    private static String text(UUID id) {
        return id == null ? null : id.toString();
    }

    private static Instant instant(OffsetDateTime at) {
        return at == null ? null : at.toInstant();
    }
}
