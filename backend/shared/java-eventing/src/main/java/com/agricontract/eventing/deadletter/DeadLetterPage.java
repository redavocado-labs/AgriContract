package com.agricontract.eventing.deadletter;

import java.util.List;

public record DeadLetterPage(List<DeadLetterView> content, int page, int size, long totalElements, int totalPages) {
}
