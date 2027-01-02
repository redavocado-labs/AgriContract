package com.agricontract.user.application.dto;

import java.io.InputStream;

// submitAccountRecoveryRequest (public form). contactTicketId: the confirmed new email and phone (D182).
// businessRegistration may be null.
public record AccountRecoverySubmission(String accountEmailOrPhone, String fullName, String idNumber,
                                        String contactTicketId, UploadedFile idDocument,
                                        UploadedFile businessRegistration) {

    public record UploadedFile(String contentType, long size, InputStream body) {
    }

    // Identity data stays out of logs.
    @Override
    public String toString() {
        return "AccountRecoverySubmission[...]";
    }
}
