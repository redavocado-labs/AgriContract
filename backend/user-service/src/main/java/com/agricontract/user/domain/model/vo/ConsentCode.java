package com.agricontract.user.domain.model.vo;

import java.util.UUID;

/** The toggleable consents (design §12, D136), each with the one scope type it is given for. */
public enum ConsentCode {
    TERMS_OF_USE(ConsentScopeType.PLATFORM),
    RFQ_AUTO_INTRODUCTION(ConsentScopeType.RFQ),
    LISTING_AUTO_INTRODUCTION(ConsentScopeType.LISTING),
    SHARE_ORIGINAL_DOCUMENTS(ConsentScopeType.CONTRACT);

    public static final String PLATFORM_SCOPE_ID = "platform";

    private final ConsentScopeType scopeType;

    ConsentCode(ConsentScopeType scopeType) {
        this.scopeType = scopeType;
    }

    public ConsentScopeType scopeType() {
        return scopeType;
    }

    /** RFQ, listing and contract consents belong to the organization; the terms of use to the person. */
    public boolean belongsToOrganization() {
        return scopeType != ConsentScopeType.PLATFORM;
    }

    /** @return the scope id as it is stored; another scope type or a malformed id is refused */
    public String requireScope(ConsentScopeType type, String scopeId) {
        if (type != scopeType) {
            throw new IllegalArgumentException(this + " is given for " + scopeType + ", not " + type);
        }
        return switch (scopeType) {
            case PLATFORM -> {
                if (!PLATFORM_SCOPE_ID.equals(scopeId)) {
                    throw new IllegalArgumentException("scopeId must be " + PLATFORM_SCOPE_ID);
                }
                yield scopeId;
            }
            case RFQ, LISTING, CONTRACT -> {
                // UUID.fromString alone also takes shortened forms
                if (scopeId == null || scopeId.length() != 36) {
                    throw new IllegalArgumentException("scopeId must be a UUID");
                }
                yield UUID.fromString(scopeId).toString();
            }
        };
    }
}
