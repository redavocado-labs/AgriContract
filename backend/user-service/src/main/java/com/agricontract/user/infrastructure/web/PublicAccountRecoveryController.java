package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.AccountRecoverySubmission;
import com.agricontract.user.application.dto.RecoveryTicketResponse;
import com.agricontract.user.application.usecase.ConfirmPhoneRecoveryUseCase;
import com.agricontract.user.application.usecase.ConfirmRecoveryContactsUseCase;
import com.agricontract.user.application.usecase.ConfirmRecoveryEmailUseCase;
import com.agricontract.user.application.usecase.ObjectAccountRecoveryUseCase;
import com.agricontract.user.application.usecase.StartPhoneRecoveryUseCase;
import com.agricontract.user.application.usecase.StartRecoveryContactsUseCase;
import com.agricontract.user.application.usecase.SubmitAccountRecoveryRequestUseCase;
import com.agricontract.user.infrastructure.web.dto.AccountRecoveryObjectionRequest;
import com.agricontract.user.infrastructure.web.dto.PhoneRecoveryConfirmRequest;
import com.agricontract.user.infrastructure.web.dto.PhoneVerificationRequest;
import com.agricontract.user.infrastructure.web.dto.RecoveryContactsConfirmRequest;
import com.agricontract.user.infrastructure.web.dto.RecoveryContactsRequest;
import com.agricontract.user.infrastructure.web.dto.RecoveryEmailConfirmRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

// Account recovery without a login (design §14, D141): no principal; the gateway rate limits every step per IP.
@RestController
@RequestMapping("/api/v1/public/account-recovery")
@RequiredArgsConstructor
public class PublicAccountRecoveryController {

    private final StartPhoneRecoveryUseCase startUseCase;
    private final ConfirmPhoneRecoveryUseCase confirmPhoneUseCase;
    private final ConfirmRecoveryEmailUseCase confirmEmailUseCase;
    private final StartRecoveryContactsUseCase startContactsUseCase;
    private final ConfirmRecoveryContactsUseCase confirmContactsUseCase;
    private final SubmitAccountRecoveryRequestUseCase submitUseCase;
    private final ObjectAccountRecoveryUseCase objectUseCase;

    @PostMapping("/phone")
    public ResponseEntity<Void> startPhoneRecovery(@RequestBody @Valid PhoneVerificationRequest request) {
        startUseCase.execute(request.phone());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/phone/confirm")
    public ResponseEntity<RecoveryTicketResponse> confirmPhoneRecovery(
            @RequestBody @Valid PhoneRecoveryConfirmRequest request) {
        return ResponseEntity.accepted().body(confirmPhoneUseCase.execute(request.phone(), request.code(),
                request.newEmail()));
    }

    @PostMapping("/email/confirm")
    public ResponseEntity<Void> confirmRecoveryEmail(@RequestBody @Valid RecoveryEmailConfirmRequest request) {
        confirmEmailUseCase.execute(request.ticketId().toString(), request.code());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/contacts")
    public ResponseEntity<RecoveryTicketResponse> startRecoveryContacts(
            @RequestBody @Valid RecoveryContactsRequest request) {
        return ResponseEntity.accepted().body(startContactsUseCase.execute(request.newEmail(), request.newPhone()));
    }

    @PostMapping("/contacts/confirm")
    public RecoveryTicketResponse confirmRecoveryContacts(
            @RequestBody @Valid RecoveryContactsConfirmRequest request) {
        return confirmContactsUseCase.execute(request.ticketId().toString(), request.emailCode(),
                request.phoneCode());
    }

    @PostMapping(value = "/requests", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Void> submitAccountRecoveryRequest(
            @RequestParam String accountEmailOrPhone,
            @RequestParam String fullName,
            @RequestParam String idNumber,
            @RequestParam UUID contactTicketId,
            @RequestPart("idDocument") MultipartFile idDocument,
            @RequestPart(value = "businessRegistration", required = false) MultipartFile businessRegistration)
            throws IOException {
        submitUseCase.execute(new AccountRecoverySubmission(accountEmailOrPhone, fullName, idNumber,
                contactTicketId.toString(), file(idDocument),
                businessRegistration == null || businessRegistration.isEmpty() ? null : file(businessRegistration)));
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/requests/{requestId}/objection")
    public ResponseEntity<Void> objectAccountRecovery(@PathVariable UUID requestId,
                                                      @RequestBody @Valid AccountRecoveryObjectionRequest request) {
        objectUseCase.execute(requestId.toString(), request.token());
        return ResponseEntity.noContent().build();
    }

    private static AccountRecoverySubmission.UploadedFile file(MultipartFile part) throws IOException {
        return new AccountRecoverySubmission.UploadedFile(part.getContentType(), part.getSize(),
                part.getInputStream());
    }
}
