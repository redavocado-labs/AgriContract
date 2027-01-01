import type {
  AuditDigestRequestedCommand,
  AuditFailureRequestedCommand,
  ReconciliationMismatchRequestedCommand,
  SecurityLockChangedRequestedCommand,
  VerifierKeyAnchorRequestedCommand,
  ActivationCancelRequestedCommand,
  BreachNoticeRequestedCommand,
  ContractActivationFailedRequestedCommand,
  ContractAnchorRequestedCommand,
  ContractDocumentReadyRequestedCommand,
  ContractTerminatedRequestedCommand,
  EscrowLegAlertRequestedCommand,
  EscrowRemedyLegAlertRequestedCommand,
  EscrowRemedyRejectedRequestedCommand,
  Level15AssignmentWaitingRequestedCommand,
  Level15InspectorAssignmentRequestedCommand,
  Level2CommissionRequestedCommand,
  MilestoneAnchorRequestedCommand,
  MilestoneFundingStatusRequestedCommand,
  MilestoneStatusRequestedCommand,
  MutualTerminationProposedRequestedCommand,
  MutualReplacementProposedRequestedCommand,
  EvidenceDocumentRequestRequestedCommand,
  RemedyFinalizedRequestedCommand,
  NotificationRecipient,
  PlotEvidenceRequestedCommand,
  ListingModerationRequestedCommand,
  OrganizationAuthorityNoticeRequestedCommand,
  OrganizationInvitationRequestedCommand,
  UserKycResultRequestedCommand,
  UserLockChangedRequestedCommand,
  AccountRecoveryNoticeRequestedCommand,
  AccountRecoveryResultRequestedCommand,
  InspectorLicenceReminderRequestedCommand,
  StaffAccountChangedRequestedCommand,
} from '../../src/application/commands';

/*
 * Fixtures for the Phase 2 notification commands
 * (contracts/events/notification-commands.yaml). The envelope is the one
 * contract-service writes to its outbox for a signed contract (#360), so the
 * contract test can hand the same object to Ajv and to the parser.
 */

const CONTRACT_ID = '3f1b9c7e-5d2a-4c8b-9e1f-7a6b5c4d3e2f';

/** The terms snapshot, trimmed to a readable subset of the signed canonical JSON. */
export const TERMS_SNAPSHOT: Record<string, unknown> = {
  agreedPrice: '92000.00',
  currency: 'VND',
  contractTemplateCode: 'VN_COFFEE_B2B',
  contractTemplateVersion: '1.0.0',
  milestoneSchedule: [
    {
      milestoneIndex: 1,
      committedQuantity: 1200,
      expectedDeliveryDate: '2027-01-15',
      graceDays: 3,
    },
  ],
  totalContractValue: '110400000.00',
};

/**
 * `signedContentHash` of `TERMS_SNAPSHOT`, computed the way contract-service
 * does (`JcsTermsCanonicalizer`): `org.erdtman.jcs.JsonCanonicalizer` 1.1, then
 * SHA-256 of the UTF-8 bytes. Written out rather than computed here, so a test
 * comparing against it does not reuse the code it checks.
 */
export const TERMS_SNAPSHOT_HASH =
  '67e2e1076c96f3df33106f897bdac5e0bdd60c2c013a63bd5f336d2fa63b493f';

export const ANCHOR_RECIPIENTS: NotificationRecipient[] = [
  {
    userId: 'd2a1f3b4-6c5d-4e7f-8a9b-0c1d2e3f4a5b',
    email: 'buyer@anchor.test',
    role: 'BUYER',
  },
  {
    userId: '9e8d7c6b-5a4f-4e3d-2c1b-0a9f8e7d6c5b',
    email: 'seller@anchor.test',
    role: 'SELLER',
  },
];

/** A valid `notification.contract_anchor_requested` message, as published. */
export function anchorEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: '1a2b3c4d-5e6f-4a8b-9c0d-1e2f3a4b5c6d',
    eventType: 'notification.contract_anchor_requested',
    eventVersion: 1,
    occurredAt: '2026-11-08T09:30:00Z',
    producer: 'contract-service',
    aggregateId: CONTRACT_ID,
    correlationId: CONTRACT_ID,
    causationId: null,
    payload: anchorPayload(),
    ...overrides,
  };
}

export function anchorPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: CONTRACT_ID,
    recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
    contractTermsSnapshot: { ...TERMS_SNAPSHOT },
    signedContentHash: TERMS_SNAPSHOT_HASH,
    signedAt: '2026-11-08T09:30:00Z',
    ...overrides,
  };
}

export const anchorBody = (overrides: Record<string, unknown> = {}): Buffer =>
  Buffer.from(JSON.stringify(anchorEnvelope(overrides)));

/** The command the parser is expected to produce from `anchorEnvelope()`. */
export function anchorCommand(): ContractAnchorRequestedCommand {
  const envelope = anchorEnvelope();
  return {
    eventId: envelope.eventId as string,
    occurredAt: anchorEnvelope().occurredAt as string,
    contractId: CONTRACT_ID,
    recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
    contractTermsSnapshot: { ...TERMS_SNAPSHOT },
    signedContentHash: TERMS_SNAPSHOT_HASH,
    signedAt: '2026-11-08T09:30:00Z',
  };
}

/*
 * `notification.activation_cancel_requested`, as contract-service writes it
 * (OutboxContractEventPublisher.activationCancelRequested): the buyer asked,
 * so the one recipient is the seller.
 */
export const CANCEL_RECIPIENT: NotificationRecipient = {
  userId: '9e8d7c6b-5a4f-4e3d-2c1b-0a9f8e7d6c5b',
  email: 'seller@cancel.test',
  role: 'SELLER',
};

export function cancelEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: '6c5d4e3f-2a1b-4c0d-9e8f-7a6b5c4d3e2f',
    eventType: 'notification.activation_cancel_requested',
    eventVersion: 1,
    occurredAt: '2026-11-09T03:00:00Z',
    producer: 'contract-service',
    aggregateId: CONTRACT_ID,
    correlationId: CONTRACT_ID,
    causationId: null,
    payload: cancelPayload(),
    ...overrides,
  };
}

export function cancelPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: CONTRACT_ID,
    recipients: [{ ...CANCEL_RECIPIENT }],
    requestedByRole: 'BUYER',
    oneSidedCancelAllowedFrom: '2026-11-14T03:00:00Z',
    ...overrides,
  };
}

export const cancelBody = (overrides: Record<string, unknown> = {}): Buffer =>
  Buffer.from(JSON.stringify(cancelEnvelope(overrides)));

/** The command the parser is expected to produce from `cancelEnvelope()`. */
export function cancelCommand(): ActivationCancelRequestedCommand {
  return {
    eventId: cancelEnvelope().eventId as string,
    occurredAt: cancelEnvelope().occurredAt as string,
    contractId: CONTRACT_ID,
    recipients: [{ ...CANCEL_RECIPIENT }],
    requestedByRole: 'BUYER',
    oneSidedCancelAllowedFrom: '2026-11-14T03:00:00Z',
  };
}

/*
 * `notification.contract_activation_failed_requested`, as contract-service
 * writes it (OutboxContractEventPublisher.contractActivationFailedRequested)
 * from escrow-service's `escrow.deposit_lock_failed`: the buyer's lock failed,
 * the seller's is held, and both parties are addressed.
 */
export const ACTIVATION_FAILED_RECIPIENTS: NotificationRecipient[] = [
  {
    userId: 'd2a1f3b4-6c5d-4e7f-8a9b-0c1d2e3f4a5b',
    email: 'buyer@activation.test',
    role: 'BUYER',
  },
  {
    userId: '9e8d7c6b-5a4f-4e3d-2c1b-0a9f8e7d6c5b',
    email: 'seller@activation.test',
    role: 'SELLER',
  },
];

export function activationFailedEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: '4b3a2c1d-0e9f-4a8b-8c7d-6e5f4a3b2c1d',
    eventType: 'notification.contract_activation_failed_requested',
    eventVersion: 1,
    occurredAt: '2026-11-10T02:00:00.123456Z',
    producer: 'contract-service',
    aggregateId: CONTRACT_ID,
    correlationId: CONTRACT_ID,
    causationId: '7d6c5b4a-3f2e-4d1c-8b0a-9f8e7d6c5b4a',
    payload: activationFailedPayload(),
    ...overrides,
  };
}

export function activationFailedPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: CONTRACT_ID,
    recipients: ACTIVATION_FAILED_RECIPIENTS.map((r) => ({ ...r })),
    failedLeg: 'BUYER',
    buyerDepositState: 'LOCK_FAILED',
    sellerDepositState: 'DEPOSIT_LOCKED',
    nextActions: ['RETRY_DEPOSIT_LOCK', 'REQUEST_ACTIVATION_CANCEL'],
    oneSidedCancelAllowedFrom: '2026-11-13T17:00:00Z',
    ...overrides,
  };
}

export const activationFailedBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(activationFailedEnvelope(overrides)));

/** The command the parser is expected to produce from `activationFailedEnvelope()`. */
export function activationFailedCommand(): ContractActivationFailedRequestedCommand {
  return {
    eventId: activationFailedEnvelope().eventId as string,
    occurredAt: activationFailedEnvelope().occurredAt as string,
    contractId: CONTRACT_ID,
    recipients: ACTIVATION_FAILED_RECIPIENTS.map((r) => ({ ...r })),
    failedLeg: 'BUYER',
    buyerDepositState: 'LOCK_FAILED',
    sellerDepositState: 'DEPOSIT_LOCKED',
    nextActions: ['RETRY_DEPOSIT_LOCK', 'REQUEST_ACTIVATION_CANCEL'],
    oneSidedCancelAllowedFrom: '2026-11-13T17:00:00Z',
  };
}

/*
 * `notification.contract_terminated_requested` for WITHDRAW_OFFER, as
 * contract-service writes it (OutboxContractEventPublisher
 * .offerWithdrawnNoticeRequested): the buyer withdrew, so the one recipient is
 * the seller; every breach, remedy and supersede field is null or empty.
 */
export const WITHDRAW_RECIPIENT: NotificationRecipient = {
  userId: '9e8d7c6b-5a4f-4e3d-2c1b-0a9f8e7d6c5b',
  email: 'seller@withdraw.test',
  role: 'SELLER',
};

export function terminatedEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: '5e4d3c2b-1a0f-4e9d-8c7b-6a5f4e3d2c1b',
    eventType: 'notification.contract_terminated_requested',
    eventVersion: 1,
    occurredAt: '2026-11-10T04:30:00.123456Z',
    producer: 'contract-service',
    aggregateId: CONTRACT_ID,
    correlationId: CONTRACT_ID,
    causationId: null,
    payload: terminatedPayload(),
    ...overrides,
  };
}

export function terminatedPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: CONTRACT_ID,
    recipients: [{ ...WITHDRAW_RECIPIENT }],
    terminationType: 'WITHDRAW_OFFER',
    requestedBy: 'BUYER',
    finalBreachingRole: null,
    breachReasonCode: null,
    remedyDecisionId: null,
    breachCaseId: null,
    affectedMilestoneIds: [],
    supersededByContractId: null,
    replacesContractId: null,
    remedyLegs: [],
    ...overrides,
  };
}

export const terminatedBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(terminatedEnvelope(overrides)));

/** The command the parser is expected to produce from `terminatedEnvelope()`. */
export function terminatedCommand(): ContractTerminatedRequestedCommand {
  return {
    eventId: terminatedEnvelope().eventId as string,
    occurredAt: terminatedEnvelope().occurredAt as string,
    contractId: CONTRACT_ID,
    recipients: [{ ...WITHDRAW_RECIPIENT }],
    terminationType: 'WITHDRAW_OFFER',
    requestedBy: 'BUYER',
    finalBreachingRole: null,
    breachReasonCode: null,
    remedyDecisionId: null,
    breachCaseId: null,
    affectedMilestoneIds: [],
    supersededByContractId: null,
    replacesContractId: null,
    remedyLegs: [],
  };
}

/** A breach termination with every field filled, to show the parser reads them all. */
export const BREACH_TERMINATION: Record<string, unknown> = {
  terminationType: 'TERMINATION_FOR_BREACH',
  requestedBy: 'SYSTEM',
  finalBreachingRole: 'SELLER',
  breachReasonCode: 'NON_DELIVERY',
  remedyDecisionId: '0a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d',
  breachCaseId: '1b2c3d4e-5f6a-4b7c-9d8e-0f1a2b3c4d5e',
  affectedMilestoneIds: [
    '2c3d4e5f-6a7b-4c8d-8e9f-1a2b3c4d5e6f',
    '3d4e5f6a-7b8c-4d9e-9f0a-2b3c4d5e6f7a',
  ],
  supersededByContractId: null,
  replacesContractId: null,
  remedyLegs: [
    {
      remedyLegId: '4e5f6a7b-8c9d-4e0f-8a1b-3c4d5e6f7a8b',
      remedyType: 'DEPOSIT_FORFEITURE',
      fundType: 'SELLER_DEPOSIT',
      role: 'SELLER',
      amount: '7126425.00',
    },
  ],
};

/*
 * `notification.user_kyc_result_requested`, as user-service writes it
 * (OutboxKycResultPublisher): the decision starts its own chain, so
 * correlationId is the command's eventId and causationId is null;
 * aggregateId is the user, and occurredAt and decidedAt are both the stored
 * decision time. This one is a rejection.
 */
export const KYC_USER_ID = '5f4e3d2c-1b0a-4f9e-8d7c-6b5a4f3e2d1c';
export const KYC_EMAIL = 'owner@kyc.test';
const KYC_EVENT_ID = '2c1b0a9f-8e7d-4c6b-9a5f-4e3d2c1b0a9f';

export function kycEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: KYC_EVENT_ID,
    eventType: 'notification.user_kyc_result_requested',
    eventVersion: 1,
    occurredAt: '2026-11-11T02:30:00.123456Z',
    producer: 'user-service',
    aggregateId: KYC_USER_ID,
    correlationId: KYC_EVENT_ID,
    causationId: null,
    payload: kycPayload(),
    ...overrides,
  };
}

export function kycPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    userId: KYC_USER_ID,
    recipientEmail: KYC_EMAIL,
    organizationName: 'Dak Lak Coffee Cooperative',
    result: 'REJECTED',
    reason: 'The business licence is not legible.',
    decidedAt: '2026-11-11T02:30:00.123456Z',
    ...overrides,
  };
}

/** A VERIFIED payload: user-service leaves `reason` out entirely. */
export function kycVerifiedPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  const payload = kycPayload({ result: 'VERIFIED', ...overrides });
  if (!('reason' in overrides)) delete payload.reason;
  return payload;
}

export const kycBody = (overrides: Record<string, unknown> = {}): Buffer =>
  Buffer.from(JSON.stringify(kycEnvelope(overrides)));

/** The command the parser is expected to produce from `kycEnvelope()`. */
export function kycCommand(): UserKycResultRequestedCommand {
  return {
    eventId: KYC_EVENT_ID,
    occurredAt: kycEnvelope().occurredAt as string,
    userId: KYC_USER_ID,
    recipientEmail: KYC_EMAIL,
    organizationName: 'Dak Lak Coffee Cooperative',
    result: 'REJECTED',
    reason: 'The business licence is not legible.',
    decidedAt: '2026-11-11T02:30:00.123456Z',
  };
}

/*
 * `notification.user_lock_changed_requested`, as user-service writes it
 * (OutboxLockChangePublisher) after applying a `reputation.locked`: the
 * command continues the reputation event's chain, so causationId is that
 * event's eventId and correlationId is inherited. effectiveUntil is always
 * written, null when no lock is left.
 */
export const LOCK_USER_ID = '3e2d1c0b-9a8f-4e7d-8c6b-5a4f3e2d1c0b';
export const LOCK_EMAIL = 'trader@lock.test';
const LOCK_EVENT_ID = '6d5c4b3a-2f1e-4d0c-9b8a-7f6e5d4c3b2a';

export function lockEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: LOCK_EVENT_ID,
    eventType: 'notification.user_lock_changed_requested',
    eventVersion: 1,
    occurredAt: '2026-11-11T04:00:00.654321Z',
    producer: 'user-service',
    aggregateId: LOCK_USER_ID,
    correlationId: '1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d',
    causationId: '9f8e7d6c-5b4a-4392-8170-6f5e4d3c2b1a',
    payload: lockPayload(),
    ...overrides,
  };
}

export function lockPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    userId: LOCK_USER_ID,
    recipientEmail: LOCK_EMAIL,
    action: 'LOCKED',
    effectiveUntil: '2026-12-11T04:00:00Z',
    reasonCode: 'STRATEGIC_ABANDONMENT',
    ...overrides,
  };
}

export const lockBody = (overrides: Record<string, unknown> = {}): Buffer =>
  Buffer.from(JSON.stringify(lockEnvelope(overrides)));

/** The command the parser is expected to produce from `lockEnvelope()`. */
export function lockCommand(): UserLockChangedRequestedCommand {
  return {
    eventId: LOCK_EVENT_ID,
    occurredAt: lockEnvelope().occurredAt as string,
    userId: LOCK_USER_ID,
    recipientEmail: LOCK_EMAIL,
    action: 'LOCKED',
    effectiveUntil: '2026-12-11T04:00:00Z',
    reasonCode: 'STRATEGIC_ABANDONMENT',
  };
}

/*
 * `notification.level1_5_assignment_waiting_requested`, as inspection-service
 * is to write it (#439, D49) when a Level 1.5 request finds no inspector: the
 * first command of a wait, WAITING_STARTED. No recipient: it goes to the
 * configured operator address.
 */
export const WAITING_CONTRACT_ID = '5b4a3c2d-1e0f-4a9b-8c7d-6e5f4a3b2c1d';
export const WAITING_MILESTONE_ID = '8c7d6e5f-4a3b-4c2d-9e1f-0a9b8c7d6e5f';
export const OPERATOR_EMAIL = 'operator@agricontract.test';
const WAITING_EVENT_ID = '2c1d0e9f-8a7b-4c6d-9e5f-4a3b2c1d0e9f';

export function waitingEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: WAITING_EVENT_ID,
    eventType: 'notification.level1_5_assignment_waiting_requested',
    eventVersion: 1,
    occurredAt: '2026-11-16T03:00:00.250Z',
    producer: 'inspection-service',
    aggregateId: WAITING_MILESTONE_ID,
    correlationId: '7e6d5c4b-3a2f-4e1d-8c0b-9a8f7e6d5c4b',
    causationId: '4f3e2d1c-0b9a-4876-9543-210fedcba987',
    payload: waitingPayload(),
    ...overrides,
  };
}

export function waitingPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: WAITING_CONTRACT_ID,
    milestoneId: WAITING_MILESTONE_ID,
    reason: 'NO_ELIGIBLE',
    waitingSince: '2026-11-16T03:00:00Z',
    stage: 'WAITING_STARTED',
    ...overrides,
  };
}

export const waitingBody = (overrides: Record<string, unknown> = {}): Buffer =>
  Buffer.from(JSON.stringify(waitingEnvelope(overrides)));

/** The command the parser is expected to produce from `waitingEnvelope()`. */
export function waitingCommand(): Level15AssignmentWaitingRequestedCommand {
  return {
    eventId: WAITING_EVENT_ID,
    occurredAt: waitingEnvelope().occurredAt as string,
    contractId: WAITING_CONTRACT_ID,
    milestoneId: WAITING_MILESTONE_ID,
    reason: 'NO_ELIGIBLE',
    waitingSince: '2026-11-16T03:00:00Z',
    stage: 'WAITING_STARTED',
  };
}

/*
 * `notification.level1_5_inspector_assignment_requested`, as inspection-service
 * is to write it (D57) when it assigns a Level 1.5 inspector: stage ASSIGNED,
 * one recipient of role INSPECTOR.
 */
export const INSPECTOR_CONTRACT_ID = '1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d';
export const INSPECTOR_MILESTONE_ID = '2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e';
export const INSPECTOR_COMMISSION_ID = '3c4d5e6f-7a8b-4c9d-8e1f-2a3b4c5d6e7f';
export const INSPECTOR_RECIPIENT = {
  userId: '4d5e6f7a-8b9c-4d0e-9f1a-2b3c4d5e6f7a',
  email: 'inspector1@inspect.test',
  role: 'INSPECTOR',
} as const satisfies NotificationRecipient;
const INSPECTOR_EVENT_ID = '5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b';

export function inspectorEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: INSPECTOR_EVENT_ID,
    eventType: 'notification.level1_5_inspector_assignment_requested',
    eventVersion: 1,
    occurredAt: '2026-11-20T02:00:00.125Z',
    producer: 'inspection-service',
    aggregateId: INSPECTOR_MILESTONE_ID,
    correlationId: '6f7a8b9c-0d1e-4f2a-9b3c-4d5e6f7a8b9c',
    causationId: '7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d',
    payload: inspectorPayload(),
    ...overrides,
  };
}

export function inspectorPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: INSPECTOR_CONTRACT_ID,
    milestoneId: INSPECTOR_MILESTONE_ID,
    commissionId: INSPECTOR_COMMISSION_ID,
    recipients: [{ ...INSPECTOR_RECIPIENT }],
    reportDueAt: '2026-11-25T10:00:00Z',
    freeCancelUntil: '2026-11-21T02:00:00Z',
    stage: 'ASSIGNED',
    ...overrides,
  };
}

export const inspectorBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(inspectorEnvelope(overrides)));

/** The command the parser is expected to produce from `inspectorEnvelope()`. */
export function inspectorCommand(): Level15InspectorAssignmentRequestedCommand {
  return {
    eventId: INSPECTOR_EVENT_ID,
    occurredAt: inspectorEnvelope().occurredAt as string,
    contractId: INSPECTOR_CONTRACT_ID,
    milestoneId: INSPECTOR_MILESTONE_ID,
    commissionId: INSPECTOR_COMMISSION_ID,
    recipient: { ...INSPECTOR_RECIPIENT },
    reportDueAt: '2026-11-25T10:00:00Z',
    freeCancelUntil: '2026-11-21T02:00:00Z',
    stage: 'ASSIGNED',
  };
}

/*
 * `notification.escrow_leg_alert_requested`, as escrow-service's leg monitor
 * is to write it (#528, D68): the buyer's deposit leg has waited on the bank
 * for its lock past the threshold, stage STUCK. No recipient: it goes to the
 * configured operator address.
 */
export const LEG_ALERT_CONTRACT_ID = '9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d';
export const LEG_ALERT_LEG_ID = '0b1c2d3e-4f5a-4b6c-9d7e-8f9a0b1c2d3e';
export const LEG_ALERT_BANK_COMMAND_ID = '1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f';
const LEG_ALERT_EVENT_ID = '2d3e4f5a-6b7c-4d8e-9f0a-1b2c3d4e5f6a';

export function legAlertEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: LEG_ALERT_EVENT_ID,
    eventType: 'notification.escrow_leg_alert_requested',
    eventVersion: 1,
    occurredAt: '2026-11-21T03:05:00.500Z',
    producer: 'escrow-service',
    aggregateId: LEG_ALERT_LEG_ID,
    correlationId: '3e4f5a6b-7c8d-4e9f-8a0b-2c3d4e5f6a7b',
    causationId: '4f5a6b7c-8d9e-4f0a-9b1c-3d4e5f6a7b8c',
    payload: legAlertPayload(),
    ...overrides,
  };
}

export function legAlertPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: LEG_ALERT_CONTRACT_ID,
    legId: LEG_ALERT_LEG_ID,
    legKind: 'DEPOSIT',
    party: 'BUYER',
    legStatus: 'REQUESTED',
    amount: '150000000.00',
    bankCommandEventId: LEG_ALERT_BANK_COMMAND_ID,
    since: '2026-11-21T03:00:00Z',
    stage: 'STUCK',
    ...overrides,
  };
}

export const legAlertBody = (overrides: Record<string, unknown> = {}): Buffer =>
  Buffer.from(JSON.stringify(legAlertEnvelope(overrides)));

/** The command the parser is expected to produce from `legAlertEnvelope()`. */
export function legAlertCommand(): EscrowLegAlertRequestedCommand {
  return {
    eventId: LEG_ALERT_EVENT_ID,
    occurredAt: legAlertEnvelope().occurredAt as string,
    contractId: LEG_ALERT_CONTRACT_ID,
    legId: LEG_ALERT_LEG_ID,
    legKind: 'DEPOSIT',
    party: 'BUYER',
    legStatus: 'REQUESTED',
    amount: '150000000.00',
    bankCommandEventId: LEG_ALERT_BANK_COMMAND_ID,
    since: '2026-11-21T03:00:00Z',
    stage: 'STUCK',
  };
}

/*
 * `notification.escrow_remedy_leg_alert_requested`, as escrow-service is to
 * write it (#609, D93): the seller's payout of a finalized remedy decision
 * was refused by the bank with no resend left. No recipient: it goes to the
 * configured operator address.
 */
export const REMEDY_CONTRACT_ID = '7e6d5c4b-3a29-4817-a6f5-e4d3c2b1a098';
export const REMEDY_DECISION_ID = '8f7e6d5c-4b3a-4928-b7a6-f5e4d3c2b1a0';
export const REMEDY_LEG_ID = '9a8f7e6d-5c4b-4a39-88b7-a6f5e4d3c2b1';
export const REMEDY_BANK_COMMAND_ID = 'a09f8e7d-6c5b-4a4b-99c8-b7a6f5e4d3c2';
const REMEDY_LEG_ALERT_EVENT_ID = 'b1a09f8e-7d6c-4b5a-8ad9-c8b7a6f5e4d3';
const REMEDY_REJECTED_EVENT_ID = 'c2b1a09f-8e7d-4c6b-9bea-d9c8b7a6f5e4';

export function remedyLegAlertEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: REMEDY_LEG_ALERT_EVENT_ID,
    eventType: 'notification.escrow_remedy_leg_alert_requested',
    eventVersion: 1,
    occurredAt: '2026-11-24T08:15:00.250Z',
    producer: 'escrow-service',
    aggregateId: REMEDY_LEG_ID,
    correlationId: 'd3c2b1a0-9f8e-4d7c-8cfb-e0d9c8b7a6f5',
    causationId: 'e4d3c2b1-a09f-4e8d-9d0c-f1e0d9c8b7a6',
    payload: remedyLegAlertPayload(),
    ...overrides,
  };
}

export function remedyLegAlertPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: REMEDY_CONTRACT_ID,
    remedyDecisionId: REMEDY_DECISION_ID,
    remedyLegId: REMEDY_LEG_ID,
    party: 'SELLER',
    amount: '45000000.00',
    bankCommandEventId: REMEDY_BANK_COMMAND_ID,
    since: '2026-11-24T08:14:59Z',
    ...overrides,
  };
}

export const remedyLegAlertBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(remedyLegAlertEnvelope(overrides)));

/** The command the parser is expected to produce from `remedyLegAlertEnvelope()`. */
export function remedyLegAlertCommand(): EscrowRemedyLegAlertRequestedCommand {
  return {
    eventId: REMEDY_LEG_ALERT_EVENT_ID,
    occurredAt: remedyLegAlertEnvelope().occurredAt as string,
    contractId: REMEDY_CONTRACT_ID,
    remedyDecisionId: REMEDY_DECISION_ID,
    remedyLegId: REMEDY_LEG_ID,
    party: 'SELLER',
    amount: '45000000.00',
    bankCommandEventId: REMEDY_BANK_COMMAND_ID,
    since: '2026-11-24T08:14:59Z',
  };
}

/*
 * `notification.escrow_remedy_rejected_requested`, as escrow-service is to
 * write it (#609, D93): it refused the same decision as a whole, because its
 * legs exceed the money still locked.
 */
export const REMEDY_REJECTED_REASON =
  'Remedy legs total 160000000.00 but only 150000000.00 is still locked for the contract';

export function remedyRejectedEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: REMEDY_REJECTED_EVENT_ID,
    eventType: 'notification.escrow_remedy_rejected_requested',
    eventVersion: 1,
    occurredAt: '2026-11-24T08:00:01.125Z',
    producer: 'escrow-service',
    aggregateId: REMEDY_DECISION_ID,
    correlationId: 'f5e4d3c2-b1a0-4f9e-8e1d-a2f1e0d9c8b7',
    payload: remedyRejectedPayload(),
    ...overrides,
  };
}

export function remedyRejectedPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: REMEDY_CONTRACT_ID,
    remedyDecisionId: REMEDY_DECISION_ID,
    reason: REMEDY_REJECTED_REASON,
    rejectedAt: '2026-11-24T08:00:00Z',
    ...overrides,
  };
}

export const remedyRejectedBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(remedyRejectedEnvelope(overrides)));

/** The command the parser is expected to produce from `remedyRejectedEnvelope()`. */
export function remedyRejectedCommand(): EscrowRemedyRejectedRequestedCommand {
  return {
    eventId: REMEDY_REJECTED_EVENT_ID,
    occurredAt: remedyRejectedEnvelope().occurredAt as string,
    contractId: REMEDY_CONTRACT_ID,
    remedyDecisionId: REMEDY_DECISION_ID,
    reason: REMEDY_REJECTED_REASON,
    rejectedAt: '2026-11-24T08:00:00Z',
  };
}

/*
 * `notification.milestone_funding_status_requested`, as contract-service is
 * to write it (milestone-escrow §6b): escrow ran out of lock retries for the
 * second milestone, statusType FUNDING_FAILED, to the buyer, the seller and
 * an operator, with the end of the cure window and escrow's reason.
 */
export const FUNDING_CONTRACT_ID = '4d3c2b1a-0f9e-4d8c-8b7a-6f5e4d3c2b1a';
export const FUNDING_MILESTONE_ID = '5e4d3c2b-1a0f-4e9d-9c8b-7a6f5e4d3c2b';
const FUNDING_EVENT_ID = '6f5e4d3c-2b1a-4f0e-8d9c-8b7a6f5e4d3c';

export const FUNDING_RECIPIENTS: NotificationRecipient[] = [
  {
    userId: '7a6f5e4d-3c2b-4a1f-9e0d-9c8b7a6f5e4d',
    email: 'buyer@funding.test',
    role: 'BUYER',
  },
  {
    userId: '8b7a6f5e-4d3c-4b2a-8f1e-0d9c8b7a6f5e',
    email: 'seller@funding.test',
    role: 'SELLER',
  },
  { userId: null, email: 'ops@funding.test', role: 'OPERATOR' },
];

export const FUNDING_REASON = 'Insufficient funds in the buyer account';

export function fundingEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: FUNDING_EVENT_ID,
    eventType: 'notification.milestone_funding_status_requested',
    eventVersion: 1,
    occurredAt: '2026-12-01T02:00:00.125Z',
    producer: 'contract-service',
    aggregateId: FUNDING_CONTRACT_ID,
    correlationId: '9c8b7a6f-5e4d-4c3b-9a2f-1e0d9c8b7a6f',
    causationId: 'a0d9c8b7-a6f5-4e4d-8c3b-2a1f0e9d8c7b',
    payload: fundingPayload(),
    ...overrides,
  };
}

export function fundingPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: FUNDING_CONTRACT_ID,
    milestoneId: FUNDING_MILESTONE_ID,
    recipients: FUNDING_RECIPIENTS.map((r) => ({ ...r })),
    statusType: 'FUNDING_FAILED',
    deadline: '2026-12-04T16:59:59.999Z',
    reason: FUNDING_REASON,
    ...overrides,
  };
}

export const fundingBody = (overrides: Record<string, unknown> = {}): Buffer =>
  Buffer.from(JSON.stringify(fundingEnvelope(overrides)));

/** The command the parser is expected to produce from `fundingEnvelope()`. */
export function fundingCommand(): MilestoneFundingStatusRequestedCommand {
  return {
    eventId: FUNDING_EVENT_ID,
    occurredAt: fundingEnvelope().occurredAt as string,
    contractId: FUNDING_CONTRACT_ID,
    milestoneId: FUNDING_MILESTONE_ID,
    recipients: FUNDING_RECIPIENTS.map((r) => ({ ...r })),
    statusType: 'FUNDING_FAILED',
    deadline: '2026-12-04T16:59:59.999Z',
    reason: FUNDING_REASON,
  };
}

/*
 * `notification.contract_document_ready_requested`, as contract-service is to
 * write it after `contract.document_generated` (design §3.3): the final
 * signed contract PDF of the anchor fixture's contract, to its buyer and
 * seller. DOCUMENT_PDF stands for the stored bytes; DOCUMENT_PDF_SHA256 is
 * their SHA-256, from sha256sum rather than from the code under test.
 */
export const DOCUMENT_ID = 'b2c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e';
export const DOCUMENT_FILE_ID = 'c3d4e5f6-a7b8-4c9d-8e0f-2a3b4c5d6e7f';
const DOCUMENT_EVENT_ID = 'd4e5f6a7-b8c9-4d0e-9f1a-3b4c5d6e7f8a';

export const DOCUMENT_PDF = Buffer.from(
  '%PDF-1.7\n% AgriContract final signed contract (test bytes)\n%%EOF\n',
  'latin1',
);
export const DOCUMENT_PDF_SHA256 =
  'b0c1599c63930fdb7a8ef24e770abedf61595981ce0fdea9277605cf6064d137';

export function documentReadyEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: DOCUMENT_EVENT_ID,
    eventType: 'notification.contract_document_ready_requested',
    eventVersion: 1,
    occurredAt: '2026-11-25T04:00:01.500Z',
    producer: 'contract-service',
    aggregateId: CONTRACT_ID,
    correlationId: 'e5f6a7b8-c9d0-4e1f-8a2b-4c5d6e7f8a9b',
    causationId: 'f6a7b8c9-d0e1-4f2a-9b3c-5d6e7f8a9b0c',
    payload: documentReadyPayload(),
    ...overrides,
  };
}

export function documentReadyPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    documentId: DOCUMENT_ID,
    contractId: CONTRACT_ID,
    recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
    fileId: DOCUMENT_FILE_ID,
    sourceContentHash: TERMS_SNAPSHOT_HASH,
    documentFileHash: DOCUMENT_PDF_SHA256,
    templateCode: 'VN_COFFEE_B2B',
    templateVersion: '1.0.0',
    generatedAt: '2026-11-25T04:00:00Z',
    ...overrides,
  };
}

export const documentReadyBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(documentReadyEnvelope(overrides)));

/** The command the parser is expected to produce from `documentReadyEnvelope()`. */
export function documentReadyCommand(): ContractDocumentReadyRequestedCommand {
  return {
    eventId: DOCUMENT_EVENT_ID,
    occurredAt: documentReadyEnvelope().occurredAt as string,
    documentId: DOCUMENT_ID,
    contractId: CONTRACT_ID,
    recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
    fileId: DOCUMENT_FILE_ID,
    sourceContentHash: TERMS_SNAPSHOT_HASH,
    documentFileHash: DOCUMENT_PDF_SHA256,
    templateCode: 'VN_COFFEE_B2B',
    templateVersion: '1.0.0',
    generatedAt: '2026-11-25T04:00:00Z',
    signingCertificateFingerprint: null,
  };
}

/** The fingerprint of a signing certificate, as `openssl x509 -fingerprint -sha256` prints it. */
export const CERTIFICATE_FINGERPRINT_SAMPLE = [
  '3A:7F:00:C1:5E:92:B4:08:DD:61:2C:F9:A3:47:8B:10',
  'E6:54:9D:2F:C8:73:1B:AA:06:F1:38:D5:4C:E9:70:BE',
].join(':');

/*
 * The three D96 commands of #147, as contract-service's
 * OutboxContractEventPublisher writes them: weights as plain decimals
 * (stripTrailingZeros), money as the contract's two-decimal string, the
 * anchor fixture's buyer and seller as recipients.
 */
export const DISPUTE_CONTRACT_ID = '6a5b4c3d-2e1f-4a0b-9c8d-7e6f5a4b3c2d';
export const DISPUTE_MILESTONE_ID = '7b6c5d4e-3f2a-4b1c-8d9e-8f7a6b5c4d3e';
export const BREACH_CASE_ID = '8c7d6e5f-4a3b-4c2d-9e0f-9a8b7c6d5e4f';
export const EVIDENCE_FILE_IDS = [
  '9d8e7f6a-5b4c-4d3e-8f1a-0b9c8d7e6f5a',
  'ae9f8a7b-6c5d-4e4f-9a2b-1c0d9e8f7a6b',
];
export const DECISION_ID = 'bf0a9b8c-7d6e-4f5a-8b3c-2d1e0f9a8b7c';
const ATTRIBUTION_ID = 'c01b0c9d-8e7f-4a6b-9c4d-3e2f1a0b9c8d';
const BUYER_ID = ANCHOR_RECIPIENTS[0].userId as string;
const SELLER_ID = ANCHOR_RECIPIENTS[1].userId as string;
export const DISPUTE_LEG_IDS = [
  'd12c1d0e-9f8a-4b7c-8d5e-4f3a2b1c0d9e',
  'e23d2e1f-0a9b-4c8d-9e6f-5a4b3c2d1e0f',
];

const envelopeOf = (
  eventId: string,
  eventType: string,
  aggregateId: string,
  payload: Record<string, unknown>,
  overrides: Record<string, unknown>,
): Record<string, unknown> => ({
  eventId,
  eventType,
  eventVersion: 1,
  occurredAt: '2026-12-02T03:30:00.250Z',
  producer: 'contract-service',
  aggregateId,
  correlationId: DISPUTE_CONTRACT_ID,
  payload,
  ...overrides,
});

const MILESTONE_STATUS_EVENT_ID = 'f34e3f2a-1b0c-4d9e-8f7a-6b5c4d3e2f1a';

export function milestoneStatusPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: DISPUTE_CONTRACT_ID,
    milestoneId: DISPUTE_MILESTONE_ID,
    recipients: [{ ...ANCHOR_RECIPIENTS[0] }],
    statusType: 'WEIGHED',
    deadline: null,
    statusData: {
      milestoneIndex: 2,
      committedQuantityKg: '1200',
      declarationNumber: 1,
      sellerDeclaredWeightKg: '1195.5',
    },
    ...overrides,
  };
}

export const milestoneStatusEnvelope = (
  overrides: Record<string, unknown> = {},
): Record<string, unknown> =>
  envelopeOf(
    MILESTONE_STATUS_EVENT_ID,
    'notification.milestone_status_requested',
    DISPUTE_MILESTONE_ID,
    milestoneStatusPayload(),
    overrides,
  );

export const milestoneStatusBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(milestoneStatusEnvelope(overrides)));

/** The command the parser is expected to produce from `milestoneStatusEnvelope()`. */
export function milestoneStatusCommand(): MilestoneStatusRequestedCommand {
  return {
    eventId: MILESTONE_STATUS_EVENT_ID,
    occurredAt: milestoneStatusEnvelope().occurredAt as string,
    contractId: DISPUTE_CONTRACT_ID,
    milestoneId: DISPUTE_MILESTONE_ID,
    recipients: [{ ...ANCHOR_RECIPIENTS[0] }],
    statusType: 'WEIGHED',
    deadline: null,
    statusData: {
      milestoneIndex: 2,
      committedQuantityKg: '1200',
      declarationNumber: 1,
      sellerDeclaredWeightKg: '1195.5',
    },
  };
}

const BREACH_NOTICE_EVENT_ID = '045f4a3b-2c1d-4e0f-9a8b-7c6d5e4f3a2b';

export function breachNoticePayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    breachCaseId: BREACH_CASE_ID,
    contractId: DISPUTE_CONTRACT_ID,
    recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
    breachReasonCode: 'SHORTFALL',
    severity: 'MATERIAL',
    evidenceRefs: [...EVIDENCE_FILE_IDS],
    ...overrides,
  };
}

export const breachNoticeEnvelope = (
  overrides: Record<string, unknown> = {},
): Record<string, unknown> =>
  envelopeOf(
    BREACH_NOTICE_EVENT_ID,
    'notification.breach_notice_requested',
    BREACH_CASE_ID,
    breachNoticePayload(),
    overrides,
  );

export const breachNoticeBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(breachNoticeEnvelope(overrides)));

/** The command the parser is expected to produce from `breachNoticeEnvelope()`. */
export function breachNoticeCommand(): BreachNoticeRequestedCommand {
  return {
    eventId: BREACH_NOTICE_EVENT_ID,
    occurredAt: breachNoticeEnvelope().occurredAt as string,
    reportedAt: '2026-12-02T03:30:00.250Z',
    breachCaseId: BREACH_CASE_ID,
    contractId: DISPUTE_CONTRACT_ID,
    recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
    breachReasonCode: 'SHORTFALL',
    severity: 'MATERIAL',
    evidenceRefs: [...EVIDENCE_FILE_IDS],
  };
}

const REMEDY_FINALIZED_EVENT_ID = '156a5b4c-3d2e-4f1a-8b9c-8d7e6f5a4b3c';

/** A seller shortfall decided by an arbitrator on one milestone: payment, refund, forfeited deposit. */
export function remedyFinalizedPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    remedyDecisionId: DECISION_ID,
    attributionDecisionId: ATTRIBUTION_ID,
    breachCaseId: BREACH_CASE_ID,
    contractId: DISPUTE_CONTRACT_ID,
    buyerId: BUYER_ID,
    sellerId: SELLER_ID,
    affectedMilestoneIds: [DISPUTE_MILESTONE_ID],
    recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
    finalBreachingRole: 'SELLER',
    breachReasonCode: 'SHORTFALL',
    qualityDisposition: null,
    decisionSource: 'ARBITRATOR',
    penaltyEligible: true,
    reputationEligible: true,
    remedyLegs: [
      {
        remedyLegId: DISPUTE_LEG_IDS[0],
        remedyType: 'PAYMENT_SETTLEMENT',
        fundType: 'MILESTONE_PAYMENT',
        role: 'SELLER',
        amount: '90000000.00',
      },
      {
        remedyLegId: DISPUTE_LEG_IDS[1],
        remedyType: 'DEPOSIT_FORFEITURE',
        fundType: 'SELLER_DEPOSIT',
        role: 'BUYER',
        amount: '5520000.00',
      },
    ],
    ...overrides,
  };
}

/** The D94 normal completion: SYSTEM, no case, no fault, both deposits back. */
export function contractCompletedPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return remedyFinalizedPayload({
    breachCaseId: null,
    affectedMilestoneIds: [],
    finalBreachingRole: null,
    breachReasonCode: null,
    qualityDisposition: null,
    decisionSource: 'SYSTEM',
    penaltyEligible: false,
    reputationEligible: false,
    remedyLegs: [
      {
        remedyLegId: DISPUTE_LEG_IDS[0],
        remedyType: 'PAYMENT_REFUND',
        fundType: 'BUYER_DEPOSIT',
        role: 'BUYER',
        amount: '11040000.00',
      },
      {
        remedyLegId: DISPUTE_LEG_IDS[1],
        remedyType: 'PAYMENT_SETTLEMENT',
        fundType: 'SELLER_DEPOSIT',
        role: 'SELLER',
        amount: '5520000.00',
      },
    ],
    ...overrides,
  });
}

export const remedyFinalizedEnvelope = (
  overrides: Record<string, unknown> = {},
): Record<string, unknown> =>
  envelopeOf(
    REMEDY_FINALIZED_EVENT_ID,
    'notification.remedy_finalized_requested',
    DECISION_ID,
    remedyFinalizedPayload(),
    overrides,
  );

export const remedyFinalizedBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(remedyFinalizedEnvelope(overrides)));

/** The command the parser is expected to produce from `remedyFinalizedEnvelope()`. */
export function remedyFinalizedCommand(): RemedyFinalizedRequestedCommand {
  const p = remedyFinalizedPayload();
  return {
    eventId: REMEDY_FINALIZED_EVENT_ID,
    occurredAt: remedyFinalizedEnvelope().occurredAt as string,
    remedyDecisionId: DECISION_ID,
    attributionDecisionId: ATTRIBUTION_ID,
    breachCaseId: BREACH_CASE_ID,
    contractId: DISPUTE_CONTRACT_ID,
    buyerId: BUYER_ID,
    sellerId: SELLER_ID,
    affectedMilestoneIds: [DISPUTE_MILESTONE_ID],
    recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
    finalBreachingRole: 'SELLER',
    breachReasonCode: 'SHORTFALL',
    qualityDisposition: null,
    decisionSource: 'ARBITRATOR',
    penaltyEligible: true,
    reputationEligible: true,
    remedyLegs: p.remedyLegs as RemedyFinalizedRequestedCommand['remedyLegs'],
  };
}

/*
 * `notification.milestone_anchor_requested`, as audit-service is to write it
 * (hash-chain design §4.3): the dispute fixture's milestone settled, its
 * audit record hash, and an OpenTimestamps proof in base64. OTS_PROOF_BASE64
 * is the 65 bytes of an .ots header (magic, version 1, sha256 op) followed by
 * the record hash; its base64 and SHA-256 come from base64 and sha256sum,
 * not from the code under test.
 */
export const ANCHOR_RECORD_HASH =
  '5d2c8e4f1a7b3c9d0e6f2a1b4c8d7e3f9a0b5c6d1e2f3a4b7c8d9e0f1a2b3c4d';
export const OTS_PROOF_BASE64 =
  'AE9wZW5UaW1lc3RhbXBzAABQcm9vZgC/ieLohOiSlAEIXSyOTxp7PJ0ObyobTI1+P5oLXG0eLzpLfI2eDxorPE0=';
export const OTS_PROOF_BYTES = 65;
export const OTS_PROOF_SHA256 =
  'cc957f0039b17968c994f2ec23378164de5188ad3b85194434efddb1fc692f98';
const MILESTONE_ANCHOR_EVENT_ID = '267b6c5d-4e3f-4a2b-9c0d-9e8f7a6b5c4d';

export function milestoneAnchorPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: DISPUTE_CONTRACT_ID,
    milestoneId: DISPUTE_MILESTONE_ID,
    recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
    recordHash: ANCHOR_RECORD_HASH,
    otsProof: OTS_PROOF_BASE64,
    settlementSummary: {
      lockedAmount: '110400000.00',
      actualAmount: '105800000.00',
    },
    ...overrides,
  };
}

export const milestoneAnchorEnvelope = (
  overrides: Record<string, unknown> = {},
): Record<string, unknown> => ({
  eventId: MILESTONE_ANCHOR_EVENT_ID,
  eventType: 'notification.milestone_anchor_requested',
  eventVersion: 1,
  occurredAt: '2026-12-03T05:00:00.500Z',
  producer: 'audit-service',
  aggregateId: DISPUTE_MILESTONE_ID,
  correlationId: '378c7d6e-5f4a-4b3c-8d1e-0f9a8b7c6d5e',
  causationId: '489d8e7f-6a5b-4c4d-9e2f-1a0b9c8d7e6f',
  payload: milestoneAnchorPayload(),
  ...overrides,
});

export const milestoneAnchorBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(milestoneAnchorEnvelope(overrides)));

/** The command the parser is expected to produce from `milestoneAnchorEnvelope()`. */
export function milestoneAnchorCommand(): MilestoneAnchorRequestedCommand {
  return {
    eventId: MILESTONE_ANCHOR_EVENT_ID,
    occurredAt: milestoneAnchorEnvelope().occurredAt as string,
    contractId: DISPUTE_CONTRACT_ID,
    milestoneId: DISPUTE_MILESTONE_ID,
    recipients: ANCHOR_RECIPIENTS.map((r) => ({ ...r })),
    recordHash: ANCHOR_RECORD_HASH,
    otsProof: OTS_PROOF_BASE64,
    settlementSummary: {
      lockedAmount: '110400000.00',
      actualAmount: '105800000.00',
    },
  };
}

/*
 * #278: the integrity and security commands of audit-service and
 * bank-service. They go to staff contacts, never to a contract's parties:
 * the Admin, and the Software Buyer contacts, one of which acts as the
 * External Verifier (hash-chain design §4.4). Contacts without a platform
 * account carry userId null, as the contract allows.
 */
export const INTEGRITY_ADMIN: NotificationRecipient = {
  userId: '0e1d2c3b-4a59-4687-9a6b-5c4d3e2f1a0b',
  email: 'admin@integrity.test',
  role: 'ADMIN',
};
export const INTEGRITY_SOFTWARE_BUYERS: NotificationRecipient[] = [
  {
    userId: null,
    email: 'audit-1@software-buyer.test',
    role: 'SOFTWARE_BUYER',
  },
  {
    userId: null,
    email: 'audit-2@software-buyer.test',
    role: 'SOFTWARE_BUYER',
  },
];
export const VERIFIER_EMAIL = 'verifier@software-buyer.test';
const VERIFIER_RECIPIENT: NotificationRecipient = {
  userId: null,
  email: VERIFIER_EMAIL,
  role: 'SOFTWARE_BUYER',
};

const integrityEnvelope =
  (
    eventId: string,
    eventType: string,
    producer: string,
    aggregateId: string,
    payload: () => Record<string, unknown>,
  ) =>
  (overrides: Record<string, unknown> = {}): Record<string, unknown> => ({
    eventId,
    eventType,
    eventVersion: 1,
    occurredAt: '2026-11-29T19:30:00Z',
    producer,
    aggregateId,
    correlationId: '5a4b3c2d-1e0f-4a9b-8c7d-6e5f4a3b2c1e',
    causationId: null,
    payload: payload(),
    ...overrides,
  });

const toBody =
  (envelope: (o?: Record<string, unknown>) => Record<string, unknown>) =>
  (overrides: Record<string, unknown> = {}): Buffer =>
    Buffer.from(JSON.stringify(envelope(overrides)));

/** The chain head of a passed weekly check. */
export const DIGEST_RECORD_HASH =
  '9c1f2e3d4b5a69788796a5b4c3d2e1f00f1e2d3c4b5a69788796a5b4c3d2e1f0';
const AUDIT_DIGEST_EVENT_ID = '6d5c4b3a-2f1e-4d0c-9b8a-7f6e5d4c3b2a';

export function auditDigestPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    recipients: INTEGRITY_SOFTWARE_BUYERS.map((r) => ({ ...r })),
    recordHash: DIGEST_RECORD_HASH,
    ...overrides,
  };
}

export const auditDigestEnvelope = integrityEnvelope(
  AUDIT_DIGEST_EVENT_ID,
  'notification.audit_digest_requested',
  'audit-service',
  'GLOBAL',
  auditDigestPayload,
);
export const auditDigestBody = toBody(auditDigestEnvelope);

export function auditDigestCommand(): AuditDigestRequestedCommand {
  return {
    eventId: AUDIT_DIGEST_EVENT_ID,
    occurredAt: auditDigestEnvelope().occurredAt as string,
    recipients: INTEGRITY_SOFTWARE_BUYERS.map((r) => ({ ...r })),
    recordHash: DIGEST_RECORD_HASH,
  };
}

/** Where a failed weekly check found its first mismatch, as audit-service might say it. */
export const FAILURE_SUMMARY: Record<string, unknown> = {
  status: 'WEEKLY_VERIFY_FAILED',
  firstMismatch: {
    recordId: '7e6d5c4b-3a2f-4e1d-8c0b-9a8f7e6d5c4b',
    position: 1042,
    sourceType: 'MILESTONE_SETTLED',
  },
  anchoredHashFound: true,
};
const AUDIT_FAILURE_EVENT_ID = '7f6e5d4c-3b2a-4e1f-8d0c-9b8a7f6e5d4c';

export function auditFailurePayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    recipients: [INTEGRITY_ADMIN, ...INTEGRITY_SOFTWARE_BUYERS].map((r) => ({
      ...r,
    })),
    failureSummary: structuredClone(FAILURE_SUMMARY),
    ...overrides,
  };
}

export const auditFailureEnvelope = integrityEnvelope(
  AUDIT_FAILURE_EVENT_ID,
  'notification.audit_failure_requested',
  'audit-service',
  'GLOBAL',
  auditFailurePayload,
);
export const auditFailureBody = toBody(auditFailureEnvelope);

export function auditFailureCommand(): AuditFailureRequestedCommand {
  return {
    eventId: AUDIT_FAILURE_EVENT_ID,
    occurredAt: auditFailureEnvelope().occurredAt as string,
    recipients: [INTEGRITY_ADMIN, ...INTEGRITY_SOFTWARE_BUYERS].map((r) => ({
      ...r,
    })),
    failureSummary: structuredClone(FAILURE_SUMMARY),
  };
}

export const SECURITY_LOCK_REASON = 'Audit hash mismatch on contract 3f1b9c7e';
const SECURITY_LOCK_EVENT_ID = '8a7f6e5d-4c3b-4a2f-9e1d-0c9b8a7f6e5d';

export function securityLockPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    recipients: [INTEGRITY_ADMIN, VERIFIER_RECIPIENT].map((r) => ({ ...r })),
    action: 'LOCKED',
    reason: SECURITY_LOCK_REASON,
    timestamp: '2026-11-29T19:29:58.250Z',
    ...overrides,
  };
}

export const securityLockEnvelope = integrityEnvelope(
  SECURITY_LOCK_EVENT_ID,
  'notification.security_lock_changed_requested',
  'bank-service',
  'SYSTEM_LOCK',
  securityLockPayload,
);
export const securityLockBody = toBody(securityLockEnvelope);

export function securityLockCommand(): SecurityLockChangedRequestedCommand {
  return {
    eventId: SECURITY_LOCK_EVENT_ID,
    occurredAt: securityLockEnvelope().occurredAt as string,
    recipients: [INTEGRITY_ADMIN, VERIFIER_RECIPIENT].map((r) => ({ ...r })),
    action: 'LOCKED',
    reason: SECURITY_LOCK_REASON,
    timestamp: '2026-11-29T19:29:58.250Z',
  };
}

export const MISMATCH_CONTRACT_ID = '9b8a7f6e-5d4c-4b3a-8f2e-1d0c9b8a7f6e';
/** A settled milestone whose ledger released less than its anchored record says. */
export const MISMATCH_SUMMARY: Record<string, unknown> = {
  milestoneId: 'ac9b8a7f-6e5d-4c4b-9a3f-2e1d0c9b8a7f',
  sourceType: 'MILESTONE_SETTLED',
  auditSettledAmount: '105800000.00',
  ledgerReleasedAmount: '105000000.00',
  difference: '800000.00',
};
const RECONCILIATION_EVENT_ID = 'bdac9b8a-7f6e-4d5c-8b4a-3f2e1d0c9b8a';

export function reconciliationPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: MISMATCH_CONTRACT_ID,
    recipients: [{ ...INTEGRITY_ADMIN }],
    mismatchSummary: structuredClone(MISMATCH_SUMMARY),
    ...overrides,
  };
}

export const reconciliationEnvelope = integrityEnvelope(
  RECONCILIATION_EVENT_ID,
  'notification.reconciliation_mismatch_requested',
  'bank-service',
  MISMATCH_CONTRACT_ID,
  reconciliationPayload,
);
export const reconciliationBody = toBody(reconciliationEnvelope);

export function reconciliationCommand(): ReconciliationMismatchRequestedCommand {
  return {
    eventId: RECONCILIATION_EVENT_ID,
    occurredAt: reconciliationEnvelope().occurredAt as string,
    contractId: MISMATCH_CONTRACT_ID,
    recipients: [{ ...INTEGRITY_ADMIN }],
    mismatchSummary: structuredClone(MISMATCH_SUMMARY),
  };
}

/** SHA-256 of a public key, as bank-service's keyId (bank design §3.5.2). */
export const VERIFIER_KEY_FINGERPRINT =
  'b5e3c1a9f7d5b3e1c9a7f5d3b1e9c7a5f3d1b9e7c5a3f1d9b7e5c3a1f9d7b5e3';
const VERIFIER_KEY_EVENT_ID = 'cebdac9b-8a7f-4e6d-9c5b-4a3f2e1d0c9b';

export function verifierKeyPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    recipientEmail: VERIFIER_EMAIL,
    publicKeyFingerprint: VERIFIER_KEY_FINGERPRINT,
    ...overrides,
  };
}

export const verifierKeyEnvelope = integrityEnvelope(
  VERIFIER_KEY_EVENT_ID,
  'notification.verifier_key_anchor_requested',
  'bank-service',
  'EXTERNAL_VERIFIER_KEY',
  verifierKeyPayload,
);
export const verifierKeyBody = toBody(verifierKeyEnvelope);

export function verifierKeyCommand(): VerifierKeyAnchorRequestedCommand {
  return {
    eventId: VERIFIER_KEY_EVENT_ID,
    occurredAt: verifierKeyEnvelope().occurredAt as string,
    recipientEmail: VERIFIER_EMAIL,
    publicKeyFingerprint: VERIFIER_KEY_FINGERPRINT,
  };
}

/*
 * `notification.plot_evidence_requested`, as product-service is to write it
 * (#142, D104): the Operator's REQUEST_EVIDENCE decision on a plot review
 * opened for an overlap and a forest risk at once, to the seller.
 */
export const PLOT_SELLER_ID = '1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f';
export const PLOT_SELLER_EMAIL = 'seller@plot.test';
export const PLOT_REGISTRY_ENTRY_ID = '2d3e4f5a-6b7c-4d8e-9f0a-1b2c3d4e5f6a';
export const PLOT_LABEL = 'Hộ Y Bluôn Êban, lô 3';
export const PLOT_OPERATOR_NOTE =
  'Lô này chồng khoảng 35% lên lô của một hộ khác ở Cư M’gar.';
const PLOT_EVIDENCE_EVENT_ID = '3e4f5a6b-7c8d-4e9f-8a1b-2c3d4e5f6a7b';

export function plotEvidenceEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: PLOT_EVIDENCE_EVENT_ID,
    eventType: 'notification.plot_evidence_requested',
    eventVersion: 1,
    occurredAt: '2026-11-29T03:00:00.250Z',
    producer: 'product-service',
    aggregateId: PLOT_REGISTRY_ENTRY_ID,
    correlationId: '4f5a6b7c-8d9e-4f0a-9b2c-3d4e5f6a7b8c',
    causationId: null,
    payload: plotEvidencePayload(),
    ...overrides,
  };
}

export function plotEvidencePayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    registryEntryId: PLOT_REGISTRY_ENTRY_ID,
    householdLabel: PLOT_LABEL,
    userId: PLOT_SELLER_ID,
    recipientEmail: PLOT_SELLER_EMAIL,
    reasons: ['OVERLAP', 'FOREST_RISK'],
    operatorNote: PLOT_OPERATOR_NOTE,
    requestedAt: '2026-11-29T03:00:00Z',
    ...overrides,
  };
}

export const plotEvidenceBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(plotEvidenceEnvelope(overrides)));

/** The command the parser is expected to produce from `plotEvidenceEnvelope()`. */
export function plotEvidenceCommand(): PlotEvidenceRequestedCommand {
  return {
    eventId: PLOT_EVIDENCE_EVENT_ID,
    occurredAt: plotEvidenceEnvelope().occurredAt as string,
    registryEntryId: PLOT_REGISTRY_ENTRY_ID,
    householdLabel: PLOT_LABEL,
    userId: PLOT_SELLER_ID,
    recipientEmail: PLOT_SELLER_EMAIL,
    reasons: ['OVERLAP', 'FOREST_RISK'],
    operatorNote: PLOT_OPERATOR_NOTE,
    requestedAt: '2026-11-29T03:00:00Z',
  };
}

/*
 * `notification.listing_moderation_requested`, as product-service is to write
 * it (D158, #901): an OPERATOR suspended one of the seller's listings.
 */
export const LISTING_SELLER_ID = '6a7b8c9d-0e1f-4a2b-8c3d-4e5f6a7b8c9d';
export const LISTING_SELLER_EMAIL = 'seller@listing.test';
export const LISTING_ID = '7b8c9d0e-1f2a-4b3c-9d4e-5f6a7b8c9d0e';
export const LISTING_PRODUCT_NAME = 'Cà phê Robusta Cư M’gar, vụ 2026';
export const LISTING_REASON =
  'Ảnh lô hàng không khớp với giấy chứng nhận đã tải lên.';
const LISTING_MODERATION_EVENT_ID = '8c9d0e1f-2a3b-4c4d-8e5f-6a7b8c9d0e1f';

export function listingModerationEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: LISTING_MODERATION_EVENT_ID,
    eventType: 'notification.listing_moderation_requested',
    eventVersion: 1,
    occurredAt: '2026-12-20T02:30:00.250Z',
    producer: 'product-service',
    aggregateId: LISTING_ID,
    correlationId: '9d0e1f2a-3b4c-4d5e-9f6a-7b8c9d0e1f2a',
    causationId: null,
    payload: listingModerationPayload(),
    ...overrides,
  };
}

export function listingModerationPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    listingId: LISTING_ID,
    productName: LISTING_PRODUCT_NAME,
    userId: LISTING_SELLER_ID,
    recipientEmail: LISTING_SELLER_EMAIL,
    action: 'SUSPENDED',
    reason: LISTING_REASON,
    occurredAt: '2026-12-20T02:30:00Z',
    ...overrides,
  };
}

export const listingModerationBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(listingModerationEnvelope(overrides)));

/** The command the parser is expected to produce from `listingModerationEnvelope()`. */
export function listingModerationCommand(): ListingModerationRequestedCommand {
  return {
    eventId: LISTING_MODERATION_EVENT_ID,
    listingId: LISTING_ID,
    productName: LISTING_PRODUCT_NAME,
    userId: LISTING_SELLER_ID,
    recipientEmail: LISTING_SELLER_EMAIL,
    action: 'SUSPENDED',
    reason: LISTING_REASON,
    occurredAt: '2026-12-20T02:30:00Z',
  };
}

/*
 * `notification.mutual_termination_proposed_requested` (D105), as
 * contract-service is to write it: the buyer proposed for the first time, so
 * the one recipient is the seller. 2026-12-01 10:00 Vietnam time (a Tuesday)
 * plus 3 Vietnam business days is Friday 2026-12-04.
 */
export const PROPOSAL_RECIPIENT: NotificationRecipient = {
  userId: '9e8d7c6b-5a4f-4e3d-2c1b-0a9f8e7d6c5b',
  email: 'seller@proposal.test',
  role: 'SELLER',
};

export function proposalEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: '1d2c3b4a-5f6e-4d7c-8b9a-0f1e2d3c4b5a',
    eventType: 'notification.mutual_termination_proposed_requested',
    eventVersion: 1,
    occurredAt: '2026-12-01T03:00:00Z',
    producer: 'contract-service',
    aggregateId: CONTRACT_ID,
    correlationId: CONTRACT_ID,
    causationId: null,
    payload: proposalPayload(),
    ...overrides,
  };
}

export function proposalPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: CONTRACT_ID,
    recipients: [{ ...PROPOSAL_RECIPIENT }],
    proposedBy: 'BUYER',
    proposedAt: '2026-12-01T03:00:00Z',
    expiresAt: '2026-12-04T03:00:00Z',
    proposalNumber: 1,
    ...overrides,
  };
}

export const proposalBody = (overrides: Record<string, unknown> = {}): Buffer =>
  Buffer.from(JSON.stringify(proposalEnvelope(overrides)));

/** The command the parser is expected to produce from `proposalEnvelope()`. */
export function proposalCommand(): MutualTerminationProposedRequestedCommand {
  return {
    eventId: proposalEnvelope().eventId as string,
    occurredAt: proposalEnvelope().occurredAt as string,
    contractId: CONTRACT_ID,
    recipients: [{ ...PROPOSAL_RECIPIENT }],
    proposedBy: 'BUYER',
    proposedAt: '2026-12-01T03:00:00Z',
    expiresAt: '2026-12-04T03:00:00Z',
    proposalNumber: 1,
  };
}

/*
 * `notification.mutual_replacement_proposed_requested` (D128): the buyer
 * proposed, so the one recipient is the seller.
 */
export function replacementEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    ...proposalEnvelope(),
    eventId: '2e3d4c5b-6a7f-4e8d-9c0b-1a2f3e4d5c6b',
    eventType: 'notification.mutual_replacement_proposed_requested',
    payload: replacementPayload(),
    ...overrides,
  };
}

export function replacementPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    contractId: CONTRACT_ID,
    recipients: [{ ...PROPOSAL_RECIPIENT }],
    proposedBy: 'BUYER',
    proposedAt: '2026-12-01T03:00:00Z',
    expiresAt: '2026-12-04T03:00:00Z',
    ...overrides,
  };
}

/** The command the parser is expected to produce from `replacementEnvelope()`. */
export const replacementCommand =
  (): MutualReplacementProposedRequestedCommand => ({
    eventId: replacementEnvelope().eventId as string,
    occurredAt: replacementEnvelope().occurredAt as string,
    contractId: CONTRACT_ID,
    recipients: [{ ...PROPOSAL_RECIPIENT }],
    proposedBy: 'BUYER',
    proposedAt: '2026-12-01T03:00:00Z',
    expiresAt: '2026-12-04T03:00:00Z',
  });

/*
 * `notification.evidence_document_request_requested` (D135): the buyer asked
 * for the originals, so two members of the seller organisation are told.
 */
export const EVIDENCE_REQUEST_ID = '3f4e5d6c-7b8a-4f9e-8d1c-2b3a4f5e6d7c';
const EVIDENCE_PACKAGE_ID = '4a5f6e7d-8c9b-4a0f-9e2d-3c4b5a6f7e8d';
const EVIDENCE_RECIPIENTS: NotificationRecipient[] = [
  {
    userId: '5b6a7f8e-9d0c-4b1a-8f3e-4d5c6b7a8f9e',
    email: 'seller1@evidence.test',
    role: 'SELLER',
  },
  {
    userId: '6c7b8a9f-0e1d-4c2b-9a4f-5e6d7c8b9a0f',
    email: 'seller2@evidence.test',
    role: 'SELLER',
  },
];

export function evidenceEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: '7d8c9b0a-1f2e-4d3c-8b5a-6f7e8d9c0b1a',
    eventType: 'notification.evidence_document_request_requested',
    eventVersion: 1,
    occurredAt: '2026-12-30T03:00:00Z',
    producer: 'audit-service',
    aggregateId: EVIDENCE_PACKAGE_ID,
    correlationId: CONTRACT_ID,
    causationId: null,
    payload: evidencePayload(),
    ...overrides,
  };
}

export function evidencePayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    packageId: EVIDENCE_PACKAGE_ID,
    requestId: EVIDENCE_REQUEST_ID,
    contractId: CONTRACT_ID,
    stage: 'REQUESTED',
    recipients: EVIDENCE_RECIPIENTS.map((r) => ({ ...r })),
    ...overrides,
  };
}

/** The command the parser is expected to produce from `evidenceEnvelope()`. */
export const evidenceCommand = (): EvidenceDocumentRequestRequestedCommand => ({
  eventId: evidenceEnvelope().eventId as string,
  occurredAt: evidenceEnvelope().occurredAt as string,
  packageId: EVIDENCE_PACKAGE_ID,
  requestId: EVIDENCE_REQUEST_ID,
  contractId: CONTRACT_ID,
  stage: 'REQUESTED',
  recipients: EVIDENCE_RECIPIENTS.map((r) => ({ ...r })),
});

/*
 * `notification.level2_commission_requested` (D114/D115), as
 * inspection-service is to write it when it creates a Level 2 commission:
 * the seller contested a quality decision. 2026-12-01 10:00 Vietnam time (a
 * Tuesday) plus 10 Vietnam business days is Tuesday 2026-12-15.
 */
export const LEVEL2_COMMISSION_ID = '6a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d';
export const LEVEL2_CONTRACT_ID = '7b2c3d4e-5f6a-4b7c-9d8e-0f1a2b3c4d5e';
export const LEVEL2_MILESTONE_ID = '8c3d4e5f-6a7b-4c8d-8e9f-1a2b3c4d5e6f';
export const LEVEL2_ORG = 'SGS Vietnam Ltd.';
export const LEVEL2_INTAKE = 'level2-intake@agricontract.test';
export const LEVEL2_ORG_RECIPIENT = {
  userId: null,
  email: 'requests@sgs.test',
  role: 'INSPECTOR',
} as const satisfies NotificationRecipient;
export const LEVEL2_BUYER = {
  userId: '9d4e5f6a-7b8c-4d9e-9f0a-2b3c4d5e6f7a',
  email: 'buyer@level2.test',
  role: 'BUYER',
} as const satisfies NotificationRecipient;
export const LEVEL2_SELLER = {
  userId: '0e5f6a7b-8c9d-4e0f-8a1b-3c4d5e6f7a8b',
  email: 'seller@level2.test',
  role: 'SELLER',
} as const satisfies NotificationRecipient;
const LEVEL2_EVENT_ID = '1f6a7b8c-9d0e-4f1a-9b2c-4d5e6f7a8b9c';

export function level2Envelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: LEVEL2_EVENT_ID,
    eventType: 'notification.level2_commission_requested',
    eventVersion: 1,
    occurredAt: '2026-12-01T03:00:00.250Z',
    producer: 'inspection-service',
    aggregateId: LEVEL2_COMMISSION_ID,
    correlationId: '2a7b8c9d-0e1f-4a2b-8c3d-5e6f7a8b9c0d',
    causationId: '3b8c9d0e-1f2a-4b3c-9d4e-6f7a8b9c0d1e',
    payload: level2Payload(),
    ...overrides,
  };
}

export function level2Payload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    commissionId: LEVEL2_COMMISSION_ID,
    contractId: LEVEL2_CONTRACT_ID,
    milestoneId: LEVEL2_MILESTONE_ID,
    org: LEVEL2_ORG,
    intakeAddress: LEVEL2_INTAKE,
    requestedAt: '2026-12-01T03:00:00Z',
    reportDueAt: '2026-12-15T03:00:00Z',
    contractContext: {
      commodity: 'COFFEE',
      issueType: 'QUALITY',
      contestedByRole: 'SELLER',
    },
    recipients: [
      { ...LEVEL2_ORG_RECIPIENT },
      { ...LEVEL2_BUYER },
      { ...LEVEL2_SELLER },
    ],
    ...overrides,
  };
}

export const level2Body = (overrides: Record<string, unknown> = {}): Buffer =>
  Buffer.from(JSON.stringify(level2Envelope(overrides)));

/** The command the parser is expected to produce from `level2Envelope()`. */
export function level2Command(): Level2CommissionRequestedCommand {
  return {
    eventId: LEVEL2_EVENT_ID,
    occurredAt: level2Envelope().occurredAt as string,
    commissionId: LEVEL2_COMMISSION_ID,
    contractId: LEVEL2_CONTRACT_ID,
    milestoneId: LEVEL2_MILESTONE_ID,
    recipients: [
      { ...LEVEL2_ORG_RECIPIENT },
      { ...LEVEL2_BUYER },
      { ...LEVEL2_SELLER },
    ],
    inspector: { ...LEVEL2_ORG_RECIPIENT },
    buyer: { ...LEVEL2_BUYER },
    seller: { ...LEVEL2_SELLER },
    org: LEVEL2_ORG,
    intakeAddress: LEVEL2_INTAKE,
    requestedAt: '2026-12-01T03:00:00Z',
    reportDueAt: '2026-12-15T03:00:00Z',
    contractContext: {
      commodity: 'COFFEE',
      issueType: 'QUALITY',
      contestedByRole: 'SELLER',
    },
  };
}

/*
 * `notification.organization_authority_notice_requested` (D132), as
 * user-service is to write it (§10.5): Nam was granted the signing authority
 * of a cooperative, and the notice goes to its legal representative, who has
 * no account, with the revoke link token.
 */
export const ORG_ID = '5a6b7c8d-9e0f-4a1b-8c2d-3e4f5a6b7c8d';
export const ORG_NAME = 'Hợp tác xã Cà phê Đắk Lắk';
export const ORG_MEMBER_NAME = 'Nguyễn Văn Nam';
export const ORG_REPRESENTATIVE_EMAIL = 'giamdoc@htx-daklak.test';
export const ORG_REVOKE_TOKEN = 'tok_6b7c8d9e0f1a2b3c';
export const ORG_WEB_APP_URL = 'https://app.agricontract.test';
const ORG_NOTICE_EVENT_ID = '6b7c8d9e-0f1a-4b2c-9d3e-4f5a6b7c8d9e';

export function orgNoticeEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: ORG_NOTICE_EVENT_ID,
    eventType: 'notification.organization_authority_notice_requested',
    eventVersion: 1,
    occurredAt: '2026-12-03T02:00:00.250Z',
    producer: 'user-service',
    aggregateId: ORG_ID,
    correlationId: '7c8d9e0f-1a2b-4c3d-8e4f-5a6b7c8d9e0f',
    causationId: null,
    payload: orgNoticePayload(),
    ...overrides,
  };
}

export function orgNoticePayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    organizationId: ORG_ID,
    organizationName: ORG_NAME,
    noticeType: 'AUTHORITY_GRANTED',
    recipientContact: ORG_REPRESENTATIVE_EMAIL,
    recipientKind: 'LEGAL_REPRESENTATIVE',
    memberName: ORG_MEMBER_NAME,
    permissions: ['SIGN', 'TRADE'],
    expiresAt: '2027-12-02T17:00:00Z',
    contractId: null,
    pendingSigningTasks: null,
    revokeLinkToken: ORG_REVOKE_TOKEN,
    ...overrides,
  };
}

export const orgNoticeBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(orgNoticeEnvelope(overrides)));

/** The command the parser is expected to produce from `orgNoticeEnvelope()`. */
export function orgNoticeCommand(): OrganizationAuthorityNoticeRequestedCommand {
  return {
    eventId: ORG_NOTICE_EVENT_ID,
    occurredAt: orgNoticeEnvelope().occurredAt as string,
    organizationId: ORG_ID,
    organizationName: ORG_NAME,
    noticeType: 'AUTHORITY_GRANTED',
    recipientKind: 'LEGAL_REPRESENTATIVE',
    recipientContact: ORG_REPRESENTATIVE_EMAIL,
    memberName: ORG_MEMBER_NAME,
    permissions: ['SIGN', 'TRADE'],
    expiresAt: '2027-12-02T17:00:00Z',
    contractId: null,
    pendingSigningTasks: null,
    revokeLinkToken: ORG_REVOKE_TOKEN,
  };
}

/*
 * `notification.organization_invitation_requested` (D132), as user-service
 * is to write it (§10.6): the cooperative invites a trader, for 7 days.
 */
export const ORG_INVITATION_ID = '8d9e0f1a-2b3c-4d4e-9f5a-6b7c8d9e0f1a';
export const ORG_INVITEE_EMAIL = 'lan@htx-daklak.test';
const ORG_INVITATION_EVENT_ID = '9e0f1a2b-3c4d-4e5f-8a6b-7c8d9e0f1a2b';

export function orgInvitationEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: ORG_INVITATION_EVENT_ID,
    eventType: 'notification.organization_invitation_requested',
    eventVersion: 1,
    occurredAt: '2026-12-03T02:00:00.250Z',
    producer: 'user-service',
    aggregateId: ORG_ID,
    correlationId: '0f1a2b3c-4d5e-4f6a-9b7c-8d9e0f1a2b3c',
    causationId: null,
    payload: orgInvitationPayload(),
    ...overrides,
  };
}

export function orgInvitationPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    invitationId: ORG_INVITATION_ID,
    organizationName: ORG_NAME,
    recipientEmail: ORG_INVITEE_EMAIL,
    permissions: ['TRADE'],
    expiresAt: '2026-12-10T02:00:00Z',
    ...overrides,
  };
}

export const orgInvitationBody = (
  overrides: Record<string, unknown> = {},
): Buffer => Buffer.from(JSON.stringify(orgInvitationEnvelope(overrides)));

/** The command the parser is expected to produce from `orgInvitationEnvelope()`. */
export function orgInvitationCommand(): OrganizationInvitationRequestedCommand {
  return {
    eventId: ORG_INVITATION_EVENT_ID,
    occurredAt: orgInvitationEnvelope().occurredAt as string,
    invitationId: ORG_INVITATION_ID,
    organizationName: ORG_NAME,
    recipientEmail: ORG_INVITEE_EMAIL,
    permissions: ['TRADE'],
    expiresAt: '2026-12-10T02:00:00Z',
  };
}

/*
 * `notification.staff_account_changed_requested` (D141), as user-service is
 * to write it (§13): an ADMIN locked an INSPECTOR, and the other ADMIN is told.
 */
export const STAFF_USER_ID = '2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e';
export const STAFF_ACTOR_ID = '3c4d5e6f-7a8b-4c9d-8e1f-2a3b4c5d6e7f';
export const STAFF_ADMIN_EMAIL = 'admin2@agricontract.test';
const STAFF_ADMIN_ID = '4d5e6f7a-8b9c-4d0e-9f2a-3b4c5d6e7f8a';
const STAFF_EVENT_ID = '5e6f7a8b-9c0d-4e1f-8a3b-4c5d6e7f8a9b';

export function staffEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: STAFF_EVENT_ID,
    eventType: 'notification.staff_account_changed_requested',
    eventVersion: 1,
    occurredAt: '2026-12-03T03:00:00.250Z',
    producer: 'user-service',
    aggregateId: STAFF_USER_ID,
    correlationId: '6f7a8b9c-0d1e-4f2a-9b4c-5d6e7f8a9b0c',
    causationId: null,
    payload: staffPayload(),
    ...overrides,
  };
}

export function staffPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    userId: STAFF_USER_ID,
    role: 'INSPECTOR',
    action: 'LOCKED',
    actorUserId: STAFF_ACTOR_ID,
    reason: 'Nghỉ việc từ 01/12/2026.',
    occurredAt: '2026-12-03T03:00:00Z',
    recipients: [
      { userId: STAFF_ADMIN_ID, email: STAFF_ADMIN_EMAIL, role: 'ADMIN' },
    ],
    ...overrides,
  };
}

/** The command the parser is expected to produce from `staffEnvelope()`. */
export function staffCommand(): StaffAccountChangedRequestedCommand {
  return {
    eventId: STAFF_EVENT_ID,
    userId: STAFF_USER_ID,
    role: 'INSPECTOR',
    action: 'LOCKED',
    actorUserId: STAFF_ACTOR_ID,
    reason: 'Nghỉ việc từ 01/12/2026.',
    occurredAt: '2026-12-03T03:00:00Z',
    recipients: [
      { userId: STAFF_ADMIN_ID, email: STAFF_ADMIN_EMAIL, role: 'ADMIN' },
    ],
  };
}

/*
 * `notification.inspector_licence_reminder_requested` (D141): the licence of
 * an INSPECTOR expires in 7 days; the INSPECTOR and an OPERATOR are told.
 */
export const LICENCE_INSPECTOR_ID = '7a8b9c0d-1e2f-4a3b-8c5d-6e7f8a9b0c1d';
export const LICENCE_INSPECTOR_EMAIL = 'inspector1@agricontract.test';
export const LICENCE_OPERATOR_EMAIL = 'operator1@agricontract.test';
const LICENCE_OPERATOR_ID = '8b9c0d1e-2f3a-4b4c-9d6e-7f8a9b0c1d2e';
const LICENCE_EVENT_ID = '9c0d1e2f-3a4b-4c5d-8e7f-8a9b0c1d2e3f';

export function licenceEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: LICENCE_EVENT_ID,
    eventType: 'notification.inspector_licence_reminder_requested',
    eventVersion: 1,
    occurredAt: '2026-12-03T00:00:00.250Z',
    producer: 'user-service',
    aggregateId: LICENCE_INSPECTOR_ID,
    correlationId: '0d1e2f3a-4b5c-4d6e-9f8a-9b0c1d2e3f4a',
    causationId: null,
    payload: licencePayload(),
    ...overrides,
  };
}

export function licencePayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    inspectorUserId: LICENCE_INSPECTOR_ID,
    stage: 'DAYS_7',
    expiresAt: '2026-12-10T17:00:00Z',
    recipients: [
      {
        userId: LICENCE_INSPECTOR_ID,
        email: LICENCE_INSPECTOR_EMAIL,
        role: 'INSPECTOR',
      },
      {
        userId: LICENCE_OPERATOR_ID,
        email: LICENCE_OPERATOR_EMAIL,
        role: 'OPERATOR',
      },
    ],
    ...overrides,
  };
}

/** The command the parser is expected to produce from `licenceEnvelope()`. */
export function licenceCommand(): InspectorLicenceReminderRequestedCommand {
  return {
    eventId: LICENCE_EVENT_ID,
    occurredAt: licenceEnvelope().occurredAt as string,
    inspectorUserId: LICENCE_INSPECTOR_ID,
    stage: 'DAYS_7',
    expiresAt: '2026-12-10T17:00:00Z',
    recipients: [
      {
        userId: LICENCE_INSPECTOR_ID,
        email: LICENCE_INSPECTOR_EMAIL,
        role: 'INSPECTOR',
      },
      {
        userId: LICENCE_OPERATOR_ID,
        email: LICENCE_OPERATOR_EMAIL,
        role: 'OPERATOR',
      },
    ],
  };
}

/*
 * `notification.account_recovery_notice_requested` (D141): a recovery by
 * identity papers waits 2 business days; the old email and another member
 * of the organisation are told, with the "Không phải tôi" link.
 */
export const RECOVERY_USER_ID = '1e2f3a4b-5c6d-4e7f-8a9b-0c1d2e3f4a5b';
export const RECOVERY_REQUEST_ID = '2f3a4b5c-6d7e-4f8a-9b0c-1d2e3f4a5b6c';
export const RECOVERY_OLD_EMAIL = 'seller.old@example.test';
export const RECOVERY_MEMBER_EMAIL = 'member@example.test';
export const RECOVERY_TOKEN = 'rcv_0123456789abcdef0123456789abcdef';
const RECOVERY_MEMBER_ID = '3a4b5c6d-7e8f-4a9b-8c1d-2e3f4a5b6c7d';
const RECOVERY_EVENT_ID = '4b5c6d7e-8f9a-4b0c-9d2e-3f4a5b6c7d8e';

export function recoveryEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: RECOVERY_EVENT_ID,
    eventType: 'notification.account_recovery_notice_requested',
    eventVersion: 1,
    occurredAt: '2026-12-03T04:00:00.250Z',
    producer: 'user-service',
    aggregateId: RECOVERY_USER_ID,
    correlationId: '5c6d7e8f-9a0b-4c1d-8e3f-4a5b6c7d8e9f',
    causationId: null,
    payload: recoveryPayload(),
    ...overrides,
  };
}

export function recoveryPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    userId: RECOVERY_USER_ID,
    requestId: RECOVERY_REQUEST_ID,
    stage: 'REQUESTED',
    waitUntil: '2026-12-07T04:00:00Z',
    objectionLinkToken: RECOVERY_TOKEN,
    recipients: [
      { userId: RECOVERY_USER_ID, email: RECOVERY_OLD_EMAIL, role: 'SELLER' },
      {
        userId: RECOVERY_MEMBER_ID,
        email: RECOVERY_MEMBER_EMAIL,
        role: 'SELLER',
      },
    ],
    ...overrides,
  };
}

/** The command the parser is expected to produce from `recoveryEnvelope()`. */
export function recoveryCommand(): AccountRecoveryNoticeRequestedCommand {
  return {
    eventId: RECOVERY_EVENT_ID,
    occurredAt: recoveryEnvelope().occurredAt as string,
    userId: RECOVERY_USER_ID,
    requestId: RECOVERY_REQUEST_ID,
    stage: 'REQUESTED',
    waitUntil: '2026-12-07T04:00:00Z',
    objectionLinkToken: RECOVERY_TOKEN,
    recipients: [
      { userId: RECOVERY_USER_ID, email: RECOVERY_OLD_EMAIL, role: 'SELLER' },
      {
        userId: RECOVERY_MEMBER_ID,
        email: RECOVERY_MEMBER_EMAIL,
        role: 'SELLER',
      },
    ],
  };
}

/*
 * `notification.account_recovery_result_requested` (D184): a papers request
 * ended; the new email of whoever sent it is told. No account in it.
 */
export const RECOVERY_RESULT_EMAIL = 'seller.new@example.test';
const RECOVERY_RESULT_EVENT_ID = '6d7e8f9a-0b1c-4d2e-8f3a-4b5c6d7e8f9a';

export function recoveryResultEnvelope(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    eventId: RECOVERY_RESULT_EVENT_ID,
    eventType: 'notification.account_recovery_result_requested',
    eventVersion: 1,
    occurredAt: '2027-01-04T04:00:00.250Z',
    producer: 'user-service',
    aggregateId: RECOVERY_REQUEST_ID,
    correlationId: '7e8f9a0b-1c2d-4e3f-8a4b-5c6d7e8f9a0b',
    causationId: null,
    payload: recoveryResultPayload(),
    ...overrides,
  };
}

export function recoveryResultPayload(
  overrides: Record<string, unknown> = {},
): Record<string, unknown> {
  return {
    requestId: RECOVERY_REQUEST_ID,
    recipientEmail: RECOVERY_RESULT_EMAIL,
    result: 'COMPLETED',
    ...overrides,
  };
}

/** The command the parser is expected to produce from `recoveryResultEnvelope()`. */
export function recoveryResultCommand(): AccountRecoveryResultRequestedCommand {
  return {
    eventId: RECOVERY_RESULT_EVENT_ID,
    occurredAt: recoveryResultEnvelope().occurredAt as string,
    requestId: RECOVERY_REQUEST_ID,
    recipientEmail: RECOVERY_RESULT_EMAIL,
    result: 'COMPLETED',
  };
}
