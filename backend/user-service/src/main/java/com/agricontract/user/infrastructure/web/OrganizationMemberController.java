package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.usecase.LeaveMyOrganizationUseCase;
import com.agricontract.user.application.dto.OrganizationAuthorizationResponse;
import com.agricontract.user.application.dto.OrganizationInvitationResponse;
import com.agricontract.user.application.dto.OrganizationMemberResponse;
import com.agricontract.user.application.dto.SubmitOrganizationAuthorizationCommand;
import com.agricontract.user.application.usecase.AnswerOrganizationInvitationUseCase;
import com.agricontract.user.application.usecase.CancelOrganizationInvitationUseCase;
import com.agricontract.user.application.usecase.InviteOrganizationMemberUseCase;
import com.agricontract.user.application.usecase.ListMyOrganizationAuthorizationsUseCase;
import com.agricontract.user.application.usecase.ListMyOrganizationMembersUseCase;
import com.agricontract.user.application.usecase.ListOrganizationInvitationsUseCase;
import com.agricontract.user.application.usecase.RemoveOrganizationMemberUseCase;
import com.agricontract.user.application.usecase.RevokeMemberAuthorizationUseCase;
import com.agricontract.user.application.usecase.SetMemberTradePermissionUseCase;
import com.agricontract.user.application.usecase.SubmitOrganizationAuthorizationUseCase;
import com.agricontract.user.infrastructure.web.dto.InviteMemberRequest;
import com.agricontract.user.infrastructure.web.dto.OrganizationAuthorizationRequest;
import com.agricontract.user.infrastructure.web.dto.RevokeAuthorizationRequest;
import com.agricontract.user.infrastructure.web.dto.SetTradePermissionRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

// Members, invitations and authorization letters of the caller's own organization (#837, design §10.2-§10.6). The use
// cases check the member's permission; SecurityConfig only the realm role.
@RestController
@RequestMapping("/api/v1/organizations")
@RequiredArgsConstructor
public class OrganizationMemberController {

    private final ListMyOrganizationMembersUseCase listMembers;
    private final RemoveOrganizationMemberUseCase removeMember;
    private final SetMemberTradePermissionUseCase setTrade;
    private final RevokeMemberAuthorizationUseCase revoke;
    private final ListMyOrganizationAuthorizationsUseCase listAuthorizations;
    private final SubmitOrganizationAuthorizationUseCase submitAuthorization;
    private final InviteOrganizationMemberUseCase invite;
    private final ListOrganizationInvitationsUseCase listInvitations;
    private final CancelOrganizationInvitationUseCase cancelInvitation;
    private final AnswerOrganizationInvitationUseCase answerInvitation;
    private final LeaveMyOrganizationUseCase leave;

    @GetMapping("/me/members")
    public List<OrganizationMemberResponse> listMyOrganizationMembers(@AuthenticationPrincipal String userId) {
        return listMembers.execute(userId);
    }

    @DeleteMapping("/me/members/{memberUserId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeOrganizationMember(@PathVariable UUID memberUserId,
                                         @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                         @AuthenticationPrincipal String userId) {
        removeMember.execute(userId, idempotencyKey, memberUserId.toString());
    }

    @PutMapping("/me/members/{memberUserId}/trade-permission")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setMemberTradePermission(@PathVariable UUID memberUserId,
                                         @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                         @RequestBody @Valid SetTradePermissionRequest request,
                                         @AuthenticationPrincipal String userId) {
        setTrade.execute(userId, idempotencyKey, memberUserId.toString(), request.granted());
    }

    @PostMapping("/me/members/{memberUserId}/authorization/revoke")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeMemberAuthorization(@PathVariable UUID memberUserId,
                                          @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                          @RequestBody @Valid RevokeAuthorizationRequest request,
                                          @AuthenticationPrincipal String userId) {
        revoke.execute(userId, idempotencyKey, memberUserId.toString(), request.permissions(), request.reason());
    }

    @PostMapping("/me/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leaveMyOrganization(@RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                    @AuthenticationPrincipal String userId) {
        leave.execute(userId, idempotencyKey);
    }

    @GetMapping("/me/authorizations")
    public List<OrganizationAuthorizationResponse> listMyOrganizationAuthorizations(
            @AuthenticationPrincipal String userId) {
        return listAuthorizations.execute(userId);
    }

    @PostMapping("/me/authorizations")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public OrganizationAuthorizationResponse submitOrganizationAuthorization(
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody @Valid OrganizationAuthorizationRequest request, @AuthenticationPrincipal String userId) {
        return submitAuthorization.execute(new SubmitOrganizationAuthorizationCommand(userId, idempotencyKey,
                request.memberUserId().toLowerCase(), request.permissions(), request.documentId().toLowerCase(),
                request.letterNumber(), request.expiresOn()));
    }

    @GetMapping("/me/invitations")
    public List<OrganizationInvitationResponse> listMyOrganizationInvitations(
            @AuthenticationPrincipal String userId) {
        return listInvitations.sent(userId);
    }

    @PostMapping("/me/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public OrganizationInvitationResponse inviteOrganizationMember(
            @RequestHeader("Idempotency-Key") UUID idempotencyKey, @RequestBody @Valid InviteMemberRequest request,
            @AuthenticationPrincipal String userId) {
        return invite.execute(userId, idempotencyKey, request.email(), request.permissions());
    }

    @DeleteMapping("/me/invitations/{invitationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelOrganizationInvitation(@PathVariable UUID invitationId,
                                             @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                             @AuthenticationPrincipal String userId) {
        cancelInvitation.execute(userId, idempotencyKey, invitationId.toString());
    }

    @GetMapping("/invitations/received")
    public List<OrganizationInvitationResponse> listReceivedOrganizationInvitations(
            @AuthenticationPrincipal String userId) {
        return listInvitations.received(userId);
    }

    @PostMapping("/invitations/{invitationId}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void acceptOrganizationInvitation(@PathVariable UUID invitationId,
                                             @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                             @AuthenticationPrincipal String userId) {
        answerInvitation.accept(userId, idempotencyKey, invitationId.toString());
    }

    @PostMapping("/invitations/{invitationId}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void declineOrganizationInvitation(@PathVariable UUID invitationId,
                                              @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                              @AuthenticationPrincipal String userId) {
        answerInvitation.decline(userId, idempotencyKey, invitationId.toString());
    }
}
