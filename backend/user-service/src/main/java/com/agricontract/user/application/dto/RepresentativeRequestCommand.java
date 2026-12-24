package com.agricontract.user.application.dto;

import java.io.InputStream;

// submitRepresentativeRequest (public form). identityDocument may be null.
public record RepresentativeRequestCommand(String taxCode, String representativeName, String contact,
                                           String requestType, String memberName, String noticeToken,
                                           UploadedFile letter, UploadedFile identityDocument) {

    public record UploadedFile(String contentType, long size, InputStream body) {
    }
}
