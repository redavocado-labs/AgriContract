package com.agricontract.rfq.application.dto;

import java.util.List;

/** RfqPage / RfqMatchPage. */
public record PageView<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    public static <T> PageView<T> of(List<T> content, int page, int size, long total) {
        return new PageView<>(List.copyOf(content), page, size, total, (int) ((total + size - 1) / size));
    }
}
