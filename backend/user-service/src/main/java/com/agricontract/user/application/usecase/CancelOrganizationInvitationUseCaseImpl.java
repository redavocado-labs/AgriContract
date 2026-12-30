package com.agricontract.user.application.usecase;

import com.agricontract.user.application.service.OrganizationMemberActions;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.OrganizationInvitation;
import com.agricontract.user.domain.repository.OrganizationInvitationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CancelOrganizationInvitationUseCaseImpl implements CancelOrganizationInvitationUseCase {

    private final OrganizationMemberActions actions;
    private final OrganizationInvitationRepository invitations;

    @Override
    public void execute(String actorId, UUID idempotencyKey, String invitationId) {
        actions.run(actorId, "CANCEL_ORGANIZATION_INVITATION", idempotencyKey, RequestFingerprint.of(invitationId),
                a -> {
            a.requireAdminister();
            OrganizationInvitation invitation = invitations.findById(invitationId)
                    .filter(i -> i.getOrganizationId().equals(a.organization().getOrganizationId()))
                    .orElseThrow(() -> OrganizationNotFoundException.invitation(invitationId));
            invitation.cancel(a.now());
            invitations.save(invitation);
            actions.audit(actorId, a.organization(), "INVITATION_CANCELLED", null, null,
                    Map.of("invitationId", invitationId), a.now());
            return null;
        });
    }
}
