package com.agricontract.user.application.dto;

// An OPERATOR read of a profile's KYC documents; actorRole as in GetKycProfileCommand. documentId is null for the
// list.
public record KycDocumentReadCommand(String targetUserId, String documentId, String actorId, String actorRole) {
}
