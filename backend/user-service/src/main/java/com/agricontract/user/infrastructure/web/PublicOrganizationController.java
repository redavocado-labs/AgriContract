package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.RepresentativeRequestCommand;
import com.agricontract.user.application.usecase.SubmitRepresentativeRequestUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

// submitRepresentativeRequest (design §10.5): public, no principal; the gateway rate limits it per IP.
@RestController
@RequestMapping("/api/v1/public/organizations")
@RequiredArgsConstructor
public class PublicOrganizationController {

    private final SubmitRepresentativeRequestUseCase submitUseCase;

    @PostMapping(value = "/representative-requests", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Void> submitRepresentativeRequest(
            @RequestParam String taxCode,
            @RequestParam String representativeName,
            @RequestParam String contact,
            @RequestParam String requestType,
            @RequestParam(required = false) String memberName,
            @RequestParam(required = false) String noticeToken,
            @RequestPart("letter") MultipartFile letter,
            @RequestPart(value = "identityDocument", required = false) MultipartFile identityDocument)
            throws IOException {
        submitUseCase.execute(new RepresentativeRequestCommand(taxCode, representativeName, contact, requestType,
                memberName, noticeToken, file(letter), identityDocument == null || identityDocument.isEmpty()
                ? null : file(identityDocument)));
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    private static RepresentativeRequestCommand.UploadedFile file(MultipartFile part) throws IOException {
        return new RepresentativeRequestCommand.UploadedFile(part.getContentType(), part.getSize(),
                part.getInputStream());
    }
}
