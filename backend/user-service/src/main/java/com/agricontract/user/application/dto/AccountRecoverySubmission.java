package com.agricontract.user.application.dto;

import java.io.InputStream;

// submitAccountRecoveryRequest (public form). businessRegistration may be null.
public record AccountRecoverySubmission(String accountEmailOrPhone, String fullName, String idNumber,
                                        String newEmail, String newPhone, UploadedFile idDocument,
                                        UploadedFile businessRegistration) {

    public record UploadedFile(String contentType, long size, InputStream body) {
    }

    // Identity data stays out of logs.
    @Override
    public String toString() {
        return "AccountRecoverySubmission[...]";
    }
}
