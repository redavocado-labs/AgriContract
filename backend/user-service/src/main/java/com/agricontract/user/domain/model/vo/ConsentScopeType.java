package com.agricontract.user.domain.model.vo;

// What a toggleable consent is given for (design §12). ORGANIZATION_APPLICATION is named by its tax code.
public enum ConsentScopeType {
    PLATFORM,
    ORGANIZATION_APPLICATION,
    RFQ,
    LISTING,
    CONTRACT
}
