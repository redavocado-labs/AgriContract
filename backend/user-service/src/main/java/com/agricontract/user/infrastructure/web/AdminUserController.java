package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.AdminUserResponse;
import com.agricontract.user.application.dto.AssignUserRoleCommand;
import com.agricontract.user.application.dto.GetKycProfileCommand;
import com.agricontract.user.application.dto.KycDecisionResponse;
import com.agricontract.user.application.dto.KycQueueItemResponse;
import com.agricontract.user.application.dto.ListUsersByVerificationStatusCommand;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.RejectUserCommand;
import com.agricontract.user.application.dto.VerifyUserCommand;
import com.agricontract.user.application.usecase.AssignUserRoleUseCase;
import com.agricontract.user.application.usecase.GetKycProfileUseCase;
import com.agricontract.user.application.usecase.ListUsersByVerificationStatusUseCase;
import com.agricontract.user.application.usecase.RejectUserUseCase;
import com.agricontract.user.application.usecase.VerifyUserUseCase;
import com.agricontract.user.common.PaginatedResponse;
import com.agricontract.user.infrastructure.web.dto.AdminUserQueryRequest;
import com.agricontract.user.infrastructure.web.dto.AssignUserRoleRequest;
import com.agricontract.user.infrastructure.web.dto.RejectUserRequest;
import com.agricontract.user.infrastructure.web.dto.VerifyUserRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

// Role checks (OPERATOR for KYC, ADMIN for role assignment) are enforced in SecurityConfig. The actor is the authenticated principal set by
// HeaderAuthenticationFilter, never re-read from the raw header, so decision and audit metadata always match who was authorized.
@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class AdminUserController {
    private final ListUsersByVerificationStatusUseCase listUsersByVerificationStatusUseCase;
    private final GetKycProfileUseCase getKycProfileUseCase;
    private final VerifyUserUseCase verifyUserUseCase;
    private final RejectUserUseCase rejectUserUseCase;
    private final AssignUserRoleUseCase assignUserRoleUseCase;

    @GetMapping
    public ResponseEntity<PaginatedResponse<KycQueueItemResponse>> listUsers(
            @ModelAttribute @Valid AdminUserQueryRequest request
    ) {
        PageResult<KycQueueItemResponse> result = listUsersByVerificationStatusUseCase.execute(
                new ListUsersByVerificationStatusCommand(request.getVerificationStatus(), request.getPage(), request.getSize()));
        return ResponseEntity.ok(PaginatedResponse.of(
                result.content(), result.page(), result.size(), result.totalElements()));
    }

    @GetMapping("/{userId}")
    public ResponseEntity<AdminUserResponse> getKycProfile(
            @PathVariable String userId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(getKycProfileUseCase.execute(
                new GetKycProfileCommand(userId, authentication.getName(), StaffRoles.of(authentication))));
    }

    @PostMapping("/{userId}/verify")
    public ResponseEntity<KycDecisionResponse> verify(
            @PathVariable String userId,
            @RequestBody @Valid VerifyUserRequest req,
            @AuthenticationPrincipal String actorId
    ) {
        return ResponseEntity.ok(verifyUserUseCase.execute(
                new VerifyUserCommand(userId, actorId, req.authorizationExpiresAt())));
    }

    @PostMapping("/{userId}/reject")
    public ResponseEntity<KycDecisionResponse> reject(
            @PathVariable String userId,
            @RequestBody @Valid RejectUserRequest req,
            @AuthenticationPrincipal String actorId
    ) {
        return ResponseEntity.ok(rejectUserUseCase.execute(
                new RejectUserCommand(userId, actorId, req.reason())));
    }

    @PutMapping("/{userId}/role")
    public ResponseEntity<AdminUserResponse> assignRole(
            @PathVariable String userId,
            @RequestBody @Valid AssignUserRoleRequest req,
            @AuthenticationPrincipal String actorId
    ) {
        return ResponseEntity.ok(assignUserRoleUseCase.execute(
                new AssignUserRoleCommand(userId, actorId, req.role())));
    }
}
