package com.agricontract.user.infrastructure.web.dto;

import com.agricontract.user.application.dto.PageResult;

import java.util.List;

// Page shape of listRoleChanges and listKycReads: exactly these five fields.
public record AuditPageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <T> AuditPageResponse<T> from(PageResult<T> result) {
        return new AuditPageResponse<>(result.content(), result.page(), result.size(), result.totalElements(),
                (int) Math.ceil((double) result.totalElements() / result.size()));
    }
}
