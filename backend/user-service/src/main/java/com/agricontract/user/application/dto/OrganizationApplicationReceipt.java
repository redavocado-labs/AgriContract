package com.agricontract.user.application.dto;

// The same 202 body for every valid tax code (design §10.6): never says whether the organization exists.
public record OrganizationApplicationReceipt(String applicationId, String message) {
    public static final String MESSAGE = "Đã nhận yêu cầu. Bạn có thể theo dõi tiến độ trong hồ sơ cá nhân.";

    public static OrganizationApplicationReceipt of(String applicationId) {
        return new OrganizationApplicationReceipt(applicationId, MESSAGE);
    }
}
