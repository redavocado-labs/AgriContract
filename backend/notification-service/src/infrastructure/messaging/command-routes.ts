import { NonRetryableError } from '@agricontract/eventing';
import {
  DocumentFileMismatchError,
  FileServiceRejectedError,
  OperatorEmailNotConfiguredError,
  OtsProofInvalidError,
  RecipientRoleRefusedError,
} from '../../application/notification-errors';
import {
  unsupportedTermination,
  type NotifyActivationCancelRequestedUseCase,
  type NotifyContractActivationFailedUseCase,
  type NotifyContractAnchorUseCase,
  type NotifyContractDocumentReadyUseCase,
  type NotifyContractTerminatedUseCase,
  type NotifyEscrowLegAlertUseCase,
  type NotifyEscrowRemedyLegAlertUseCase,
  type NotifyEscrowRemedyRejectedUseCase,
  type NotifyLevel15AssignmentWaitingUseCase,
  type NotifyLevel15InspectorAssignmentUseCase,
  type NotifyLevel2CommissionRequestedUseCase,
  type NotifyMilestoneFundingStatusUseCase,
  type NotifyMilestoneStatusUseCase,
  type NotifyBreachNoticeUseCase,
  type NotifyRemedyFinalizedUseCase,
  type NotifyMilestoneAnchorUseCase,
  type NotifyAuditDigestUseCase,
  type NotifyAuditFailureUseCase,
  type NotifySecurityLockChangedUseCase,
  type NotifyReconciliationMismatchUseCase,
  type NotifyVerifierKeyAnchorUseCase,
  type NotifyMutualTerminationProposedUseCase,
  type NotifyMutualReplacementProposedUseCase,
  type NotifyEvidenceDocumentRequestUseCase,
  type NotifyContractActivatedUseCase,
  type NotifyContractOfferReceivedUseCase,
  type NotifyContractSignatureRecordedUseCase,
  type NotifyUserKycResultUseCase,
  type NotifyPlotEvidenceRequestedUseCase,
  type NotifyListingModerationUseCase,
  type NotifyUserLockChangedUseCase,
  type NotifyOrganizationAuthorityNoticeUseCase,
  type NotifyOrganizationInvitationUseCase,
  type NotifyStaffAccountChangedUseCase,
  type NotifyInspectorLicenceReminderUseCase,
  type NotifyAccountRecoveryNoticeUseCase,
  type NotifyAccountRecoveryResultUseCase,
} from '../../application/use-cases';
import {
  CONTRACT_TERMINATED_REQUESTED,
  parseActivationCancelRequested,
  parseContractActivationFailedRequested,
  parseContractAnchorRequested,
  parseContractDocumentReadyRequested,
  parseContractTerminatedRequested,
  parseEscrowLegAlertRequested,
  parseEscrowRemedyLegAlertRequested,
  parseEscrowRemedyRejectedRequested,
  parseLevel15AssignmentWaitingRequested,
  parseLevel15InspectorAssignmentRequested,
  parseLevel2CommissionRequested,
  parseMilestoneFundingStatusRequested,
  parseMilestoneStatusRequested,
  parseBreachNoticeRequested,
  parseRemedyFinalizedRequested,
  parseMilestoneAnchorRequested,
  parseAuditDigestRequested,
  parseAuditFailureRequested,
  parseSecurityLockChangedRequested,
  parseReconciliationMismatchRequested,
  parseVerifierKeyAnchorRequested,
  parseMutualTerminationProposedRequested,
  parseMutualReplacementProposedRequested,
  parseEvidenceDocumentRequestRequested,
  parseContractActivatedRequested,
  parseContractOfferReceivedRequested,
  parseContractSignatureRecordedRequested,
  parseUserKycResultRequested,
  parsePlotEvidenceRequested,
  parseListingModerationRequested,
  parseUserLockChangedRequested,
  parseOrganizationAuthorityNoticeRequested,
  parseOrganizationInvitationRequested,
  parseStaffAccountChangedRequested,
  parseInspectorLicenceReminderRequested,
  parseAccountRecoveryNoticeRequested,
  parseAccountRecoveryResultRequested,
  unsupportedCommand,
} from './notification-command.parsers';
import type { CommandRoutingKey } from './topology';

/** Injection token of the command routing table built by commandRoutes. */
export const COMMAND_ROUTES = Symbol('COMMAND_ROUTES');

export type CommandRoutes = Record<
  CommandRoutingKey,
  (body: Buffer) => Promise<void>
>;

export interface CommandUseCases {
  contractAnchor: NotifyContractAnchorUseCase;
  activationCancelRequested: NotifyActivationCancelRequestedUseCase;
  contractActivationFailed: NotifyContractActivationFailedUseCase;
  contractTerminated: NotifyContractTerminatedUseCase;
  userKycResult: NotifyUserKycResultUseCase;
  userLockChanged: NotifyUserLockChangedUseCase;
  organizationAuthorityNotice: NotifyOrganizationAuthorityNoticeUseCase;
  organizationInvitation: NotifyOrganizationInvitationUseCase;
  staffAccountChanged: NotifyStaffAccountChangedUseCase;
  inspectorLicenceReminder: NotifyInspectorLicenceReminderUseCase;
  accountRecoveryNotice: NotifyAccountRecoveryNoticeUseCase;
  accountRecoveryResult: NotifyAccountRecoveryResultUseCase;
  level15AssignmentWaiting: NotifyLevel15AssignmentWaitingUseCase;
  level15InspectorAssignment: NotifyLevel15InspectorAssignmentUseCase;
  level2CommissionRequested: NotifyLevel2CommissionRequestedUseCase;
  escrowLegAlert: NotifyEscrowLegAlertUseCase;
  escrowRemedyLegAlert: NotifyEscrowRemedyLegAlertUseCase;
  escrowRemedyRejected: NotifyEscrowRemedyRejectedUseCase;
  milestoneFundingStatus: NotifyMilestoneFundingStatusUseCase;
  contractDocumentReady: NotifyContractDocumentReadyUseCase;
  milestoneStatus: NotifyMilestoneStatusUseCase;
  breachNotice: NotifyBreachNoticeUseCase;
  remedyFinalized: NotifyRemedyFinalizedUseCase;
  milestoneAnchor: NotifyMilestoneAnchorUseCase;
  auditDigest: NotifyAuditDigestUseCase;
  auditFailure: NotifyAuditFailureUseCase;
  securityLockChanged: NotifySecurityLockChangedUseCase;
  reconciliationMismatch: NotifyReconciliationMismatchUseCase;
  verifierKeyAnchor: NotifyVerifierKeyAnchorUseCase;
  mutualTerminationProposed: NotifyMutualTerminationProposedUseCase;
  mutualReplacementProposed: NotifyMutualReplacementProposedUseCase;
  evidenceDocumentRequest: NotifyEvidenceDocumentRequestUseCase;
  plotEvidenceRequested: NotifyPlotEvidenceRequestedUseCase;
  contractOfferReceived: NotifyContractOfferReceivedUseCase;
  contractSignatureRecorded: NotifyContractSignatureRecordedUseCase;
  contractActivated: NotifyContractActivatedUseCase;
  listingModeration: NotifyListingModerationUseCase;
}

/**
 * Phase 2 command -> parser -> use case, per queue; the counterpart of
 * legacyRoutes for the envelope commands of notification-commands.yaml. A
 * Record over CommandRoutingKey: the compiler rejects a command of TOPOLOGY
 * left without a route.
 */
export function commandRoutes(u: CommandUseCases): CommandRoutes {
  return {
    'notification.contract_anchor_requested': (b) =>
      u.contractAnchor.execute(parseContractAnchorRequested(b)),
    'notification.activation_cancel_requested': (b) =>
      u.activationCancelRequested.execute(parseActivationCancelRequested(b)),
    'notification.contract_activation_failed_requested': (b) =>
      u.contractActivationFailed.execute(
        parseContractActivationFailedRequested(b),
      ),
    'notification.contract_terminated_requested': async (b) => {
      const command = parseContractTerminatedRequested(b);
      const reason = unsupportedTermination(command);
      if (reason !== null) {
        throw unsupportedCommand(
          CONTRACT_TERMINATED_REQUESTED,
          command.eventId,
          reason,
        );
      }
      await u.contractTerminated.execute(command);
    },
    'notification.contract_document_ready_requested': (b) =>
      documentMail(() =>
        u.contractDocumentReady.execute(parseContractDocumentReadyRequested(b)),
      ),
    'notification.milestone_status_requested': (b) =>
      u.milestoneStatus.execute(parseMilestoneStatusRequested(b)),
    'notification.breach_notice_requested': (b) =>
      u.breachNotice.execute(parseBreachNoticeRequested(b)),
    'notification.remedy_finalized_requested': (b) =>
      u.remedyFinalized.execute(parseRemedyFinalizedRequested(b)),
    'notification.milestone_anchor_requested': (b) =>
      documentMail(() =>
        u.milestoneAnchor.execute(parseMilestoneAnchorRequested(b)),
      ),
    'notification.milestone_funding_status_requested': (b) =>
      u.milestoneFundingStatus.execute(parseMilestoneFundingStatusRequested(b)),
    'notification.user_kyc_result_requested': (b) =>
      u.userKycResult.execute(parseUserKycResultRequested(b)),
    'notification.user_lock_changed_requested': (b) =>
      u.userLockChanged.execute(parseUserLockChangedRequested(b)),
    'notification.organization_authority_notice_requested': (b) =>
      u.organizationAuthorityNotice.execute(
        parseOrganizationAuthorityNoticeRequested(b),
      ),
    'notification.organization_invitation_requested': (b) =>
      u.organizationInvitation.execute(parseOrganizationInvitationRequested(b)),
    // Recipient roles are checked by the use cases: a wrong one is refused
    // before anyone is mailed, straight to the DLQ, as for the staff mails.
    'notification.staff_account_changed_requested': (b) =>
      staffMail(() =>
        u.staffAccountChanged.execute(parseStaffAccountChangedRequested(b)),
      ),
    'notification.inspector_licence_reminder_requested': (b) =>
      staffMail(() =>
        u.inspectorLicenceReminder.execute(
          parseInspectorLicenceReminderRequested(b),
        ),
      ),
    'notification.account_recovery_notice_requested': (b) =>
      staffMail(() =>
        u.accountRecoveryNotice.execute(parseAccountRecoveryNoticeRequested(b)),
      ),
    'notification.account_recovery_result_requested': (b) =>
      u.accountRecoveryResult.execute(parseAccountRecoveryResultRequested(b)),
    'notification.level1_5_assignment_waiting_requested': (b) =>
      operatorAlert(() =>
        u.level15AssignmentWaiting.execute(
          parseLevel15AssignmentWaitingRequested(b),
        ),
      ),
    'notification.level1_5_inspector_assignment_requested': (b) =>
      u.level15InspectorAssignment.execute(
        parseLevel15InspectorAssignmentRequested(b),
      ),
    'notification.level2_commission_requested': (b) =>
      u.level2CommissionRequested.execute(parseLevel2CommissionRequested(b)),
    'notification.escrow_leg_alert_requested': (b) =>
      operatorAlert(() =>
        u.escrowLegAlert.execute(parseEscrowLegAlertRequested(b)),
      ),
    'notification.escrow_remedy_leg_alert_requested': (b) =>
      operatorAlert(() =>
        u.escrowRemedyLegAlert.execute(parseEscrowRemedyLegAlertRequested(b)),
      ),
    'notification.escrow_remedy_rejected_requested': (b) =>
      operatorAlert(() =>
        u.escrowRemedyRejected.execute(parseEscrowRemedyRejectedRequested(b)),
      ),
    'notification.audit_digest_requested': (b) =>
      staffMail(() => u.auditDigest.execute(parseAuditDigestRequested(b))),
    'notification.audit_failure_requested': (b) =>
      staffMail(() => u.auditFailure.execute(parseAuditFailureRequested(b))),
    'notification.security_lock_changed_requested': (b) =>
      staffMail(() =>
        u.securityLockChanged.execute(parseSecurityLockChangedRequested(b)),
      ),
    'notification.reconciliation_mismatch_requested': (b) =>
      staffMail(() =>
        u.reconciliationMismatch.execute(
          parseReconciliationMismatchRequested(b),
        ),
      ),
    'notification.verifier_key_anchor_requested': (b) =>
      u.verifierKeyAnchor.execute(parseVerifierKeyAnchorRequested(b)),
    'notification.mutual_termination_proposed_requested': (b) =>
      u.mutualTerminationProposed.execute(
        parseMutualTerminationProposedRequested(b),
      ),
    'notification.mutual_replacement_proposed_requested': (b) =>
      u.mutualReplacementProposed.execute(
        parseMutualReplacementProposedRequested(b),
      ),
    'notification.evidence_document_request_requested': (b) =>
      u.evidenceDocumentRequest.execute(
        parseEvidenceDocumentRequestRequested(b),
      ),
    'notification.plot_evidence_requested': (b) =>
      u.plotEvidenceRequested.execute(parsePlotEvidenceRequested(b)),
    'notification.contract_offer_received_requested': (b) =>
      u.contractOfferReceived.execute(parseContractOfferReceivedRequested(b)),
    'notification.contract_signature_recorded_requested': (b) =>
      u.contractSignatureRecorded.execute(
        parseContractSignatureRecordedRequested(b),
      ),
    'notification.contract_activated_requested': (b) =>
      u.contractActivated.execute(parseContractActivatedRequested(b)),
    'notification.listing_moderation_requested': (b) =>
      u.listingModeration.execute(parseListingModerationRequested(b)),
  };
}

/**
 * Sends an integrity or security email to staff contacts (#278). A command
 * naming a recipient whose role it may not reach (a buyer on the
 * reconciliation alert, say) is refused before anyone is mailed, and no
 * redelivery of the same bytes can change that: straight to the DLQ.
 */
async function staffMail(send: () => Promise<void>): Promise<void> {
  try {
    await send();
  } catch (err) {
    if (err instanceof RecipientRoleRefusedError) {
      throw new NonRetryableError(err.message);
    }
    throw err;
  }
}

/**
 * Sends an evidence email with an attachment: the final contract PDF, or a
 * milestone's OpenTimestamps proof. A PDF that does not hash to the
 * command's documentFileHash, a read file-service refuses for good (401,
 * size cap), or an otsProof that is not a usable proof cannot get better on
 * redelivery: straight to the DLQ, unsent. Not READY and unavailable stay
 * retryable.
 */
async function documentMail(send: () => Promise<void>): Promise<void> {
  try {
    await send();
  } catch (err) {
    if (
      err instanceof DocumentFileMismatchError ||
      err instanceof FileServiceRejectedError ||
      err instanceof OtsProofInvalidError
    ) {
      throw new NonRetryableError(err.message);
    }
    throw err;
  }
}

/**
 * Sends a staff alert to OPERATOR_EMAIL. No retry can find an address before
 * OPERATOR_EMAIL is set and the service restarted: straight to the DLQ, with
 * the message that says so.
 */
async function operatorAlert(send: () => Promise<void>): Promise<void> {
  try {
    await send();
  } catch (err) {
    if (err instanceof OperatorEmailNotConfiguredError) {
      throw new NonRetryableError(err.message);
    }
    throw err;
  }
}
