package com.agricontract.user.application.dto;

// One file.ready / file.failed, checked against the frozen schema. failureReason is null for file.ready.
public record KycFileScan(String eventId, String eventType, String fileId, boolean ready, String failureReason) {
}
