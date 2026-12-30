package com.agricontract.user.application.usecase;

import com.agricontract.user.application.port.TransactionRunner;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationNotices;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationAuditEvent;
import com.agricontract.user.domain.model.OrganizationAuthorization;
import com.agricontract.user.domain.model.vo.AuthorizationStatus;
import com.agricontract.user.domain.model.vo.LicenceReminderStage;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.repository.OrganizationAuditRepository;
import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Letters near or past their end (design §10.4): reminders 7 and 2 days before, once per letter and stage, and EXPIRED
 * with its notice after the end. The permission itself stops at the end without this job. A letter is mentioned only
 * while it is the one the permission rests on: a longer letter for the same member, or having become the legal
 * representative, makes its end uninteresting. Each letter has its own transaction, and one that fails does not stop the
 * others.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProcessAuthorizationEndsUseCaseImpl implements ProcessAuthorizationEndsUseCase {

    private final OrganizationAuthorizationRepository authorizations;
    private final OrganizationRepository organizations;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationAuditRepository audit;
    private final OrganizationNotices notices;
    private final TransactionRunner transactions;
    private final Clock clock;

    @Override
    public int execute() {
        Instant now = OrganizationClock.now(clock);
        int handled = 0;
        for (OrganizationAuthorizationRepository.Ending ending : authorizations.findActiveEndingBy(
                now.plus(LicenceReminderStage.DAYS_7.before()))) {
            try {
                if (transactions.inReadCommittedTransaction(() -> process(ending, now))) {
                    handled++;
                }
            } catch (RuntimeException e) {
                log.error("event=organization_authorization_end_failed authorizationId={}", ending.authorizationId(),
                        e);
            }
        }
        return handled;
    }

    private boolean process(OrganizationAuthorizationRepository.Ending ending, Instant now) {
        Organization organization = organizations.lockById(ending.organizationId()).orElseThrow();
        OrganizationAuthorization letter = authorizations.findById(ending.authorizationId()).orElseThrow();
        if (letter.getStatus() != AuthorizationStatus.ACTIVE) {
            return false;
        }
        Set<OrganizationPermission> affected = restingOn(letter);
        if (now.isAfter(letter.getExpiresAt())) {
            letter.expired();
            authorizations.save(letter);
            audit.append(new OrganizationAuditEvent("SYSTEM", "SYSTEM", "AUTHORIZATION_EXPIRED",
                    organization.getOrganizationId(), null, letter.getReviewId(), null,
                    Map.of("authorizationId", letter.getAuthorizationId(), "memberUserId", letter.getMemberUserId()),
                    now));
            if (!affected.isEmpty()) {
                notices.expired(organization, letter.getMemberUserId(), affected, letter.getExpiresAt(), now);
            }
            if (affected.contains(OrganizationPermission.SIGN)) {
                notices.ifNoSignerLeft(organization, now);
            }
            return true;
        }
        LicenceReminderStage stage = LicenceReminderStage.dueFor(Duration.between(now, letter.getExpiresAt()));
        if (stage == null || affected.isEmpty()
                || !authorizations.recordReminder(letter.getAuthorizationId(), stage, now)) {
            return false;
        }
        notices.expiring(organization, letter.getMemberUserId(), stage, affected, letter.getExpiresAt(), now);
        return true;
    }

    private Set<OrganizationPermission> restingOn(OrganizationAuthorization letter) {
        Set<OrganizationPermission> resting = EnumSet.noneOf(OrganizationPermission.class);
        memberships.findByUser(letter.getMemberUserId())
                .filter(m -> m.getOrganizationId().equals(letter.getOrganizationId()) && !m.isLegalRepresentative())
                .ifPresent(m -> letter.getPermissions().stream()
                        .filter(p -> m.getPermissions().contains(p) && letter.getExpiresAt().equals(m.endOf(p)))
                        .forEach(resting::add));
        return resting;
    }
}
