package com.agricontract.user.application.service;

import com.agricontract.user.application.dto.AuthorityNotice;
import com.agricontract.user.application.port.OrganizationNoticePublisher;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.LicenceReminderStage;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationNoticeTokenRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Emails about authority in an organization (design §10.3-§10.5), one command per recipient, written in the caller's
 * transaction. The legal representative is told with or without an account and gets the single-use revoke link while the
 * authority is in force. A recipient without a verified address is skipped with a warning.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrganizationNotices {

    private final OrganizationMembershipRepository memberships;
    private final OrganizationNoticeTokenRepository noticeTokens;
    private final OrganizationNoticePublisher publisher;
    private final UserProfileRepository users;

    /** "Nam vừa được cấp quyền ký thay công ty". */
    public void granted(Organization organization, String memberUserId, Set<OrganizationPermission> permissions,
                        Instant expiresAt, Instant now) {
        toRepresentative(organization, "AUTHORITY_GRANTED", memberUserId, permissions, expiresAt, true, now);
    }

    public void expiring(Organization organization, String memberUserId, LicenceReminderStage stage,
                         Set<OrganizationPermission> permissions, Instant expiresAt, Instant now) {
        String type = stage == LicenceReminderStage.DAYS_7 ? "AUTHORIZATION_EXPIRING_7_DAYS"
                : "AUTHORIZATION_EXPIRING_2_DAYS";
        toEveryone(organization, type, memberUserId, permissions, expiresAt, true, now);
    }

    public void expired(Organization organization, String memberUserId, Set<OrganizationPermission> permissions,
                        Instant expiresAt, Instant now) {
        toEveryone(organization, "AUTHORIZATION_EXPIRED", memberUserId, permissions, expiresAt, false, now);
    }

    public void removed(Organization organization, String memberUserId, Instant now) {
        send(organization, "MEMBER_REMOVED", "MEMBER", emailOf(memberUserId), memberUserId, Set.of(), null, null,
                now);
    }

    /**
     * After SIGN was lost: tells the administrators when nobody can sign any more. The number of waiting signing tasks
     * is contract-service's and is left out.
     */
    public void ifNoSignerLeft(Organization organization, Instant now) {
        if (memberships.countSigners(organization.getOrganizationId(), now) > 0) {
            return;
        }
        List<OrganizationMembership> administrators = administrators(organization, now);
        administrators.forEach(a -> send(organization, "NO_SIGNER_LEFT", "ADMINISTRATOR", emailOf(a.getUserId()),
                null, Set.of(), null, null, now));
        if (administrators.isEmpty()) {
            toRepresentative(organization, "NO_SIGNER_LEFT", null, Set.of(), null, false, now);
        }
    }

    private void toEveryone(Organization organization, String type, String memberUserId,
                            Set<OrganizationPermission> permissions, Instant expiresAt, boolean revokeLink,
                            Instant now) {
        send(organization, type, "MEMBER", emailOf(memberUserId), memberUserId, permissions, expiresAt, null, now);
        administrators(organization, now).stream()
                .filter(a -> !a.isLegalRepresentative() && !a.getUserId().equals(memberUserId))
                .forEach(a -> send(organization, type, "ADMINISTRATOR", emailOf(a.getUserId()), memberUserId,
                        permissions, expiresAt, null, now));
        toRepresentative(organization, type, memberUserId, permissions, expiresAt, revokeLink, now);
    }

    private void toRepresentative(Organization organization, String type, String memberUserId,
                                  Set<OrganizationPermission> permissions, Instant expiresAt, boolean revokeLink,
                                  Instant now) {
        Optional<String> email = Optional.ofNullable(organization.getLegalRepresentativeUserId())
                .flatMap(this::emailOf).or(() -> Optional.ofNullable(organization.getLegalRepresentativeContact()));
        String token = null;
        if (revokeLink && email.isPresent()) {
            token = NoticeTokens.newToken();
            noticeTokens.insert(NoticeTokens.hash(token), organization.getOrganizationId(), memberUserId, now);
        }
        send(organization, type, "LEGAL_REPRESENTATIVE", email, memberUserId, permissions, expiresAt, token, now);
    }

    private void send(Organization organization, String type, String kind, Optional<String> email,
                      String memberUserId, Set<OrganizationPermission> permissions, Instant expiresAt, String token,
                      Instant now) {
        if (email.isEmpty()) {
            log.warn("event=authority_notice_skipped organizationId={} member={} type={} recipient={}"
                    + " reason=no_verified_email", organization.getOrganizationId(), memberUserId, type, kind);
            return;
        }
        String memberName = memberUserId == null ? null : users.findById(new UserId(memberUserId))
                .map(UserProfile::getOrganizationName).orElse(null);
        publisher.authorityNotice(new AuthorityNotice(organization.getOrganizationId(), organization.getLegalName(),
                type, kind, email.get(), memberName, permissions.stream().sorted().map(Enum::name).toList(),
                expiresAt, token, now));
    }

    private List<OrganizationMembership> administrators(Organization organization, Instant now) {
        return memberships.findByOrganization(organization.getOrganizationId()).stream()
                .filter(m -> m.permissionsInEffect(now).contains(OrganizationPermission.ADMINISTER)).toList();
    }

    private Optional<String> emailOf(String userId) {
        return users.findById(new UserId(userId)).map(UserProfile::verifiedContactEmail);
    }
}
