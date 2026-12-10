package com.agricontract.inspection.application.dto;

public record Email(String senderDomain, String spfDkimResult, String subject, String receivedAt) {}
