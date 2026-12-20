package com.agricontract.user.application.dto;

import java.time.Instant;

/**
 * Internal projection: no profile or contact information leaves user-service. authorizationExpiresAt is the licence
 * expiry (null = no expiry), so inspection-service keeps only inspectors whose licence is still valid at the report
 * deadline of a new assignment without a call per user (#877, D141).
 */
public record EligibleInspectorResponse(String userId, Instant authorizationExpiresAt) { }
