package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.CreateStaffAccountCommand;
import com.agricontract.user.application.dto.SetInspectorLicenceCommand;
import com.agricontract.user.application.dto.StaffAccountResponse;
import com.agricontract.user.application.dto.StaffLockCommand;
import com.agricontract.user.application.usecase.CreateStaffAccountUseCase;
import com.agricontract.user.application.usecase.LockStaffAccountUseCase;
import com.agricontract.user.application.usecase.SetInspectorLicenceUseCase;
import com.agricontract.user.infrastructure.web.dto.CreateStaffAccountRequest;
import com.agricontract.user.infrastructure.web.dto.InspectorLicenceRequest;
import com.agricontract.user.infrastructure.web.dto.RoleParam;
import com.agricontract.user.infrastructure.web.dto.StaffLockRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Staff accounts (user-service design §13, D141): ADMIN creates, locks and unlocks; OPERATOR enters the INSPECTOR licence
// (SecurityConfig). The actor is the authenticated principal.
@RestController
@RequestMapping("/api/v1/admin/staff")
@RequiredArgsConstructor
public class AdminStaffController {
    private final CreateStaffAccountUseCase createStaffAccountUseCase;
    private final LockStaffAccountUseCase lockStaffAccountUseCase;
    private final SetInspectorLicenceUseCase setInspectorLicenceUseCase;

    @PostMapping
    public ResponseEntity<StaffAccountResponse> create(@RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                                       @RequestBody @Valid CreateStaffAccountRequest request,
                                                       @AuthenticationPrincipal String actorId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(createStaffAccountUseCase.execute(
                new CreateStaffAccountCommand(actorId, idempotencyKey, request.email(), request.displayName(),
                        RoleParam.toDomain(request.role()))));
    }

    @PostMapping("/{userId}/lock")
    public StaffAccountResponse lock(@PathVariable String userId,
                                     @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                     @RequestBody @Valid StaffLockRequest request,
                                     @AuthenticationPrincipal String actorId) {
        return lockStaffAccountUseCase.lock(new StaffLockCommand(actorId, idempotencyKey, userId, request.reason()));
    }

    @PostMapping("/{userId}/unlock")
    public StaffAccountResponse unlock(@PathVariable String userId,
                                       @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                       @RequestBody @Valid StaffLockRequest request,
                                       @AuthenticationPrincipal String actorId) {
        return lockStaffAccountUseCase.unlock(new StaffLockCommand(actorId, idempotencyKey, userId,
                request.reason()));
    }

    @PutMapping("/{userId}/inspector-licence")
    public StaffAccountResponse setInspectorLicence(@PathVariable String userId,
                                                    @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                                    @RequestBody @Valid InspectorLicenceRequest request,
                                                    @AuthenticationPrincipal String actorId) {
        return setInspectorLicenceUseCase.execute(new SetInspectorLicenceCommand(actorId, idempotencyKey, userId,
                request.authorizationExpiresAt(), request.reason()));
    }
}
