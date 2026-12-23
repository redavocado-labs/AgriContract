package com.agricontract.escrow.application.dto;

import java.util.List;

public record ResultPage<T>(List<T> content, int page, int size, long totalElements) {

    public long totalPages() {
        return (totalElements + size - 1) / size;
    }
}
