package com.agricontract.inspection.application.dto;

import java.time.Instant;

/** Transport-independent commands and results. Change preserves PATCH absence versus explicit null. */
public final class Level2Operations {
    private Level2Operations() { }
    public record Change<T>(boolean present, T value) {
        public static <T> Change<T> absent() { return new Change<>(false, null); }
        public static <T> Change<T> of(T value) { return new Change<>(true, value); }
        public T or(T previous) { return present ? value : previous; }
    }
    public sealed interface Write permits Create, Update { }
    public record Create(String name, String requestEmail, String certificateNumber, String lookupSource,
                         String note) implements Write { }
    public record Update(Change<String> requestEmail, Change<String> certificateNumber,
                         Change<String> lookupSource, Change<String> note, Change<Boolean> active) implements Write { }
    public record Organisation(String organisationId, String name, boolean active, String requestEmail,
                               String certificateNumber, String lookupSource, String note, Instant addedAt) {
        public Organisation redacted() {
            return new Organisation(organisationId, name, active, null, null, null, null, addedAt);
        }
    }
    public record ActiveOrganisation(String organisationId, String name) { }
    public record CommissionDetails(String commissionId, String contractId, String milestoneId,
                                    String buyerId, String sellerId, String org, String status,
                                    Instant requestedAt, Instant reportDueAt, String caseId, Instant confirmedAt) { }
}
