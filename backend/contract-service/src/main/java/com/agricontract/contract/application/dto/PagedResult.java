package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.repository.PageQuery;

import java.util.List;

public record PagedResult<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last,
        boolean empty
) {
    public static <T> PagedResult<T> of(List<T> content, PageQuery page, long totalElements) {
        int totalPages = (int) Math.ceil((double) totalElements / page.size());
        return new PagedResult<>(content, page.page(), page.size(), totalElements, totalPages, page.page() == 0,
                totalPages == 0 || page.page() >= totalPages - 1, content.isEmpty());
    }
}
