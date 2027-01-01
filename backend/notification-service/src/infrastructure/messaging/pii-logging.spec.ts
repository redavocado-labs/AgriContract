/**
 * Review #172 [BLOCKER]: recipient emails and payload text must never reach
 * the logs. These tests run a delivery end to end (real consumer, eventing
 * handleDelivery with its retries, use case, sender, nodemailer adapter with a
 * fake transport) and capture every line written through the Nest Logger.
 */
import { Logger } from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import type { AmqpMessageLike } from '@agricontract/eventing';
import type { Channel } from 'amqplib';
import { InMemoryNotificationLogRepository } from '../../../test/support/fakes';
import { NotificationSender } from '../../application/notification-sender';
import {
  NotifyActivationCancelRequestedUseCase,
  NotifyContractActivationFailedUseCase,
  NotifyContractTerminatedUseCase,
  NotifyUserKycResultUseCase,
  NotifyPlotEvidenceRequestedUseCase,
  NotifyListingModerationUseCase,
  NotifyOrganizationAuthorityNoticeUseCase,
  NotifyOrganizationInvitationUseCase,
  NotifyStaffAccountChangedUseCase,
  NotifyInspectorLicenceReminderUseCase,
  NotifyAccountRecoveryNoticeUseCase,
  NotifyAccountRecoveryResultUseCase,
  NotifyContractActivatedUseCase,
  NotifyContractOfferReceivedUseCase,
  NotifyContractSignatureRecordedUseCase,
  NotifyUserLockChangedUseCase,
  NotifyLevel15AssignmentWaitingUseCase,
  NotifyLevel15InspectorAssignmentUseCase,
  NotifyEscrowLegAlertUseCase,
  NotifyEscrowRemedyLegAlertUseCase,
  NotifyEscrowRemedyRejectedUseCase,
  NotifyMilestoneFundingStatusUseCase,
  NotifyContractDocumentReadyUseCase,
  NotifyMilestoneStatusUseCase,
  NotifyBreachNoticeUseCase,
  NotifyRemedyFinalizedUseCase,
  NotifyMilestoneAnchorUseCase,
  NotifyAuditDigestUseCase,
  NotifyAuditFailureUseCase,
  NotifySecurityLockChangedUseCase,
  NotifyReconciliationMismatchUseCase,
  NotifyVerifierKeyAnchorUseCase,
  NotifyMutualTerminationProposedUseCase,
  NotifyMutualReplacementProposedUseCase,
  NotifyEvidenceDocumentRequestUseCase,
  NotifyLevel2CommissionRequestedUseCase,
  NotifyContractAnchorUseCase,
  NotifyCategoryApprovedUseCase,
  NotifyCategoryRejectedUseCase,
} from '../../application/use-cases';
import { validate, type AppConfig } from '../../config/env.validation';
import { NodemailerEmailAdapter } from '../email/nodemailer-email.adapter';
import type { AmqpService, ChannelReadyCallback } from './amqp.provider';
import {
  anchorEnvelope,
  anchorPayload,
  activationFailedEnvelope,
  activationFailedPayload,
  cancelEnvelope,
  cancelPayload,
  proposalEnvelope,
  proposalPayload,
  terminatedEnvelope,
  terminatedPayload,
  kycEnvelope,
  kycPayload,
  plotEvidenceEnvelope,
  plotEvidencePayload,
  listingModerationEnvelope,
  listingModerationPayload,
  orgNoticeEnvelope,
  orgNoticePayload,
  orgInvitationEnvelope,
  orgInvitationPayload,
  staffEnvelope,
  staffPayload,
  recoveryEnvelope,
  recoveryPayload,
  recoveryResultEnvelope,
  recoveryResultPayload,
  lockEnvelope,
  lockPayload,
  waitingEnvelope,
  legAlertEnvelope,
  remedyLegAlertEnvelope,
  remedyRejectedEnvelope,
  REMEDY_REJECTED_REASON,
  inspectorEnvelope,
  inspectorPayload,
  level2Envelope,
  level2Payload,
} from '../../../test/support/commands';
import { commandRoutes } from './command-routes';
import { legacyRoutes } from './legacy-routes';
import { NotificationEventConsumer } from './notification-event.consumer';

const BUYER = 'buyer.nguyen@example.test';
const SELLER = 'seller.tran@example.test';
const NAME = 'Nguyễn Văn A';

type OnMessage = (msg: AmqpMessageLike | null) => void;

function captureLogs(): string[] {
  const lines: string[] = [];
  for (const level of ['log', 'warn', 'error', 'debug', 'verbose'] as const) {
    jest
      .spyOn(Logger.prototype, level)
      .mockImplementation((...args: unknown[]) => {
        lines.push(args.map((a) => JSON.stringify(a) ?? String(a)).join(' '));
      });
  }
  return lines;
}

/** Wires the real delivery path with a fake broker channel and a fake SMTP transport. */
async function harness(
  sendMail: jest.Mock,
  operatorEmail: string | null = 'ops@agricontract.test',
) {
  const config = new ConfigService<AppConfig, true>(
    validate({
      GATEWAY_INTERNAL_SECRET: 'gateway-test',
      SERVICE_INTERNAL_SECRET: 'service-test',
    }),
  );
  const email = new NodemailerEmailAdapter(config, () => ({ sendMail }));
  const sender = new NotificationSender(
    new InMemoryNotificationLogRepository(),
    email,
  );
  const routes = legacyRoutes({
    categoryApproved: new NotifyCategoryApprovedUseCase(sender),
    categoryRejected: new NotifyCategoryRejectedUseCase(sender),
  });

  let ready!: ChannelReadyCallback;
  const amqp = {
    onChannelReady: (cb: ChannelReadyCallback) => {
      ready = cb;
      return Promise.resolve();
    },
  } as unknown as AmqpService;
  const consumers = new Map<string, OnMessage>();
  const nacks: Array<boolean | undefined> = [];
  const channel = {
    consume: (queue: string, onMessage: OnMessage) => {
      consumers.set(queue, onMessage);
      return Promise.resolve({ consumerTag: queue });
    },
    ack: () => undefined,
    nack: (_m: unknown, _all: boolean, requeue: boolean) =>
      void nacks.push(requeue),
    cancel: () => Promise.resolve(),
  };

  const commands = commandRoutes({
    contractAnchor: new NotifyContractAnchorUseCase(sender),
    activationCancelRequested: new NotifyActivationCancelRequestedUseCase(
      sender,
    ),
    contractActivationFailed: new NotifyContractActivationFailedUseCase(sender),
    contractTerminated: new NotifyContractTerminatedUseCase(sender),
    userKycResult: new NotifyUserKycResultUseCase(sender),
    userLockChanged: new NotifyUserLockChangedUseCase(sender),
    level15AssignmentWaiting: new NotifyLevel15AssignmentWaitingUseCase(
      sender,
      operatorEmail,
    ),
    level15InspectorAssignment: new NotifyLevel15InspectorAssignmentUseCase(
      sender,
    ),
    level2CommissionRequested: new NotifyLevel2CommissionRequestedUseCase(
      sender,
    ),
    escrowLegAlert: new NotifyEscrowLegAlertUseCase(sender, operatorEmail),
    escrowRemedyLegAlert: new NotifyEscrowRemedyLegAlertUseCase(
      sender,
      operatorEmail,
    ),
    escrowRemedyRejected: new NotifyEscrowRemedyRejectedUseCase(
      sender,
      operatorEmail,
    ),
    milestoneFundingStatus: new NotifyMilestoneFundingStatusUseCase(sender),
    contractDocumentReady: new NotifyContractDocumentReadyUseCase(sender, {
      readReady: () => Promise.reject(new Error('no file-service here')),
    }),
    milestoneStatus: new NotifyMilestoneStatusUseCase(sender),
    breachNotice: new NotifyBreachNoticeUseCase(sender),
    remedyFinalized: new NotifyRemedyFinalizedUseCase(sender),
    milestoneAnchor: new NotifyMilestoneAnchorUseCase(sender),
    auditDigest: new NotifyAuditDigestUseCase(sender),
    auditFailure: new NotifyAuditFailureUseCase(sender),
    securityLockChanged: new NotifySecurityLockChangedUseCase(sender),
    reconciliationMismatch: new NotifyReconciliationMismatchUseCase(sender),
    verifierKeyAnchor: new NotifyVerifierKeyAnchorUseCase(sender),
    mutualTerminationProposed: new NotifyMutualTerminationProposedUseCase(
      sender,
    ),
    plotEvidenceRequested: new NotifyPlotEvidenceRequestedUseCase(sender),
    listingModeration: new NotifyListingModerationUseCase(sender),
    organizationAuthorityNotice: new NotifyOrganizationAuthorityNoticeUseCase(
      sender,
      'http://localhost:5173',
    ),
    organizationInvitation: new NotifyOrganizationInvitationUseCase(
      sender,
      'http://localhost:5173',
    ),
    staffAccountChanged: new NotifyStaffAccountChangedUseCase(sender),
    inspectorLicenceReminder: new NotifyInspectorLicenceReminderUseCase(sender),
    accountRecoveryNotice: new NotifyAccountRecoveryNoticeUseCase(
      sender,
      'http://localhost:5173',
    ),
    accountRecoveryResult: new NotifyAccountRecoveryResultUseCase(sender),
    contractOfferReceived: new NotifyContractOfferReceivedUseCase(sender),
    contractSignatureRecorded: new NotifyContractSignatureRecordedUseCase(
      sender,
    ),
    contractActivated: new NotifyContractActivatedUseCase(sender),
    mutualReplacementProposed: new NotifyMutualReplacementProposedUseCase(
      sender,
      'http://localhost:5173',
    ),
    evidenceDocumentRequest: new NotifyEvidenceDocumentRequestUseCase(
      sender,
      'http://localhost:5173',
    ),
  });
  const consumer = new NotificationEventConsumer(amqp, routes, commands);
  await consumer.onModuleInit();
  await ready(channel as unknown as Channel);

  const deliver = (queue: string, body: string) =>
    consumers.get(queue)!({ content: Buffer.from(body), fields: {} });
  return { deliver, nacks };
}

describe('no personal data in the logs', () => {
  beforeEach(() => jest.useFakeTimers());
  afterEach(() => {
    jest.useRealTimers();
    jest.restoreAllMocks();
  });

  it('SMTP rejection quoting the recipient: retries and dead-letter log only eventId and code', async () => {
    const lines = captureLogs();
    const sendMail = jest
      .fn()
      .mockRejectedValue(
        Object.assign(
          new Error(
            `Can't send mail - all recipients were rejected: 550 5.1.1 <${BUYER}>: Recipient address rejected`,
          ),
          { code: 'EENVELOPE', responseCode: 550, rejected: [BUYER] },
        ),
      );
    const { deliver, nacks } = await harness(sendMail);

    deliver(
      'notification-svc.category.rejected',
      JSON.stringify({
        eventId: 'evt-smtp-1',
        name: 'Ca Phe',
        proposedByEmail: BUYER,
        rejectionReason: `Trung ten voi danh muc cua ${NAME}`,
        proposedByName: NAME,
      }),
    );
    await jest.advanceTimersByTimeAsync(15_000); // 3 attempts, 5s + 10s backoff

    expect(sendMail).toHaveBeenCalledTimes(3);
    expect(nacks).toEqual([false]); // dead-lettered
    const log = lines.join('\n');
    expect(log).toContain('evt-smtp-1');
    expect(log).toContain('EENVELOPE/550');
    expect(log).toMatch(/Event dead-lettered/);
    for (const secret of [BUYER, SELLER, NAME, 'Recipient address rejected']) {
      expect(log).not.toContain(secret);
    }
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/); // no email address at all
  });

  it('malformed JSON holding personal data: the dead-letter log shows no payload text', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.category.approved',
      `{"eventId":"evt-json-1","proposedByEmail":"${SELLER}","proposedByName":"${NAME}",`,
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]);
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed category.approved payload: not valid JSON',
    );
    for (const secret of [SELLER, NAME, 'proposedByName']) {
      expect(log).not.toContain(secret);
    }
  });

  /*
   * A Phase 2 command carries its addresses inside `payload.recipients`, so
   * a rejected command is the one case where the parser has read an address
   * before failing.
   */
  it('a rejected notification command: the dead-letter log shows no recipient address', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.contract_anchor_requested',
      JSON.stringify(
        anchorEnvelope({
          payload: anchorPayload({
            recipients: [{ userId: null, email: BUYER, role: 'BANK' }],
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // dead-lettered at once, no retry
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed notification.contract_anchor_requested command',
    );
    expect(log).toContain('recipients[0].role');
    expect(log).not.toContain(BUYER);
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
  });

  it.each([
    [
      'a malformed one',
      { recipients: [{ userId: 'not-a-uuid', email: BUYER, role: 'BUYER' }] },
      'Malformed notification.contract_terminated_requested command',
    ],
    [
      'one its template refuses',
      {
        recipients: [{ userId: null, email: BUYER, role: 'BUYER' }],
        terminationType: 'TERMINATION_FOR_BREACH',
      },
      'Unsupported notification.contract_terminated_requested command: TERMINATION_FOR_BREACH without a finalBreachingRole',
    ],
  ])(
    'a contract-terminated command, %s: dead-lettered at once, the log shows no address',
    async (_case, patch, expected) => {
      const lines = captureLogs();
      const sendMail = jest.fn();
      const { deliver, nacks } = await harness(sendMail);

      deliver(
        'notification-svc.notification.contract_terminated_requested',
        JSON.stringify(
          terminatedEnvelope({ payload: terminatedPayload(patch) }),
        ),
      );
      await jest.advanceTimersByTimeAsync(0);

      expect(nacks).toEqual([false]); // dead-lettered at once, no retry
      expect(sendMail).not.toHaveBeenCalled();
      const log = lines.join('\n');
      expect(log).toContain(expected);
      expect(log).not.toContain(BUYER);
      expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
    },
  );

  it('a rejected termination proposal: the dead-letter log shows no recipient address', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.mutual_termination_proposed_requested',
      JSON.stringify(
        proposalEnvelope({
          payload: proposalPayload({
            recipients: [{ userId: null, email: SELLER, role: 'BUYER' }],
            proposalNumber: 4,
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // dead-lettered at once, no retry
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed notification.mutual_termination_proposed_requested command',
    );
    expect(log).toContain('proposalNumber');
    expect(log).not.toContain(SELLER);
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
  });

  it('a rejected activation-cancel command: the dead-letter log shows no recipient address', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.activation_cancel_requested',
      JSON.stringify(
        cancelEnvelope({
          payload: cancelPayload({
            recipients: [
              { userId: 'not-a-uuid', email: BUYER, role: 'SELLER' },
            ],
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // dead-lettered at once, no retry
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed notification.activation_cancel_requested command',
    );
    expect(log).toContain('recipients[0].userId');
    expect(log).not.toContain(BUYER);
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
  });

  it('a rejected inspector-assignment command (two recipients): the dead-letter log shows no address', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.level1_5_inspector_assignment_requested',
      JSON.stringify(
        inspectorEnvelope({
          payload: inspectorPayload({
            recipients: [
              { userId: null, email: BUYER, role: 'INSPECTOR' },
              { userId: null, email: SELLER, role: 'INSPECTOR' },
            ],
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // dead-lettered at once, no retry
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed notification.level1_5_inspector_assignment_requested command',
    );
    expect(log).toContain('exactly one inspector');
    expect(log).not.toContain(BUYER);
    expect(log).not.toContain(SELLER);
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
  });

  it.each([
    [
      'two buyers',
      {
        recipients: [
          { userId: null, email: SELLER, role: 'INSPECTOR' },
          {
            userId: '9d4e5f6a-7b8c-4d9e-9f0a-2b3c4d5e6f7a',
            email: BUYER,
            role: 'BUYER',
          },
          {
            userId: '0e5f6a7b-8c9d-4e0f-8a1b-3c4d5e6f7a8b',
            email: BUYER,
            role: 'BUYER',
          },
        ],
      },
      'repeats the role BUYER',
    ],
    [
      'an address as contestedByRole',
      {
        contractContext: {
          commodity: 'COFFEE',
          issueType: 'QUALITY',
          contestedByRole: BUYER,
        },
      },
      'in contractContext: field',
    ],
    [
      'a bad intake address',
      { intakeAddress: `${BUYER} ${SELLER}` },
      'intakeAddress',
    ],
  ])(
    'a rejected Level 2 commission (%s): the dead-letter log shows no address',
    async (_case, patch, reason) => {
      const lines = captureLogs();
      const { deliver, nacks } = await harness(jest.fn());

      deliver(
        'notification-svc.notification.level2_commission_requested',
        JSON.stringify(level2Envelope({ payload: level2Payload(patch) })),
      );
      await jest.advanceTimersByTimeAsync(0);

      expect(nacks).toEqual([false]); // dead-lettered at once, no retry
      const log = lines.join('\n');
      expect(log).toContain(
        'Malformed notification.level2_commission_requested command',
      );
      expect(log).toContain(reason);
      expect(log).not.toContain(BUYER);
      expect(log).not.toContain(SELLER);
      expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
    },
  );

  it('a rejected activation-failed command: the dead-letter log quotes no address, even one in a bad enum item', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.contract_activation_failed_requested',
      JSON.stringify(
        activationFailedEnvelope({
          payload: activationFailedPayload({
            recipients: [{ userId: null, email: SELLER, role: 'SELLER' }],
            nextActions: ['RETRY_DEPOSIT_LOCK', BUYER],
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // dead-lettered at once, no retry
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed notification.contract_activation_failed_requested command',
    );
    expect(log).toContain('nextActions[1]');
    expect(log).not.toContain(BUYER);
    expect(log).not.toContain(SELLER);
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
  });

  it('a rejected KYC-result command: the dead-letter log quotes neither the address, the organisation nor the reason', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.user_kyc_result_requested',
      JSON.stringify(
        kycEnvelope({
          payload: kycPayload({
            recipientEmail: BUYER,
            organizationName: NAME,
            reason: `Call ${SELLER}`,
            result: BUYER,
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // dead-lettered at once, no retry
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed notification.user_kyc_result_requested command',
    );
    // The log line is JSON, so the quotes around the field name are escaped.
    expect(log).toContain('must be one of VERIFIED, REJECTED');
    expect(log).not.toContain(BUYER);
    expect(log).not.toContain(SELLER);
    expect(log).not.toContain(NAME);
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
  });

  it('a rejected plot evidence command: the dead-letter log quotes neither the address, the plot label nor the note', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.plot_evidence_requested',
      JSON.stringify(
        plotEvidenceEnvelope({
          payload: plotEvidencePayload({
            recipientEmail: SELLER,
            householdLabel: NAME,
            operatorNote: `Call ${BUYER} `.repeat(60),
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // dead-lettered at once, no retry
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed notification.plot_evidence_requested command',
    );
    expect(log).toContain('must be 1 to 1000 characters, got');
    expect(log).not.toContain(BUYER);
    expect(log).not.toContain(SELLER);
    expect(log).not.toContain(NAME);
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
  });

  it('a rejected listing moderation command: the dead-letter log quotes neither the address, the product name nor the reason', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.listing_moderation_requested',
      JSON.stringify(
        listingModerationEnvelope({
          payload: listingModerationPayload({
            recipientEmail: SELLER,
            productName: NAME,
            reason: `Call ${BUYER} `.repeat(60),
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // dead-lettered at once, no retry
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed notification.listing_moderation_requested command',
    );
    expect(log).toContain('must be 1 to 500 characters, got');
    expect(log).not.toContain(BUYER);
    expect(log).not.toContain(SELLER);
    expect(log).not.toContain(NAME);
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
  });

  it('an authority notice to a phone number (D149): dead-lettered, and the log quotes neither the number nor the names', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());
    const phone = '+84 912 345 678';

    deliver(
      'notification-svc.notification.organization_authority_notice_requested',
      JSON.stringify(
        orgNoticeEnvelope({
          payload: orgNoticePayload({
            recipientContact: phone,
            organizationName: NAME,
            memberName: NAME,
            revokeLinkToken: 'tok_secret_value',
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // dead-lettered at once, no retry
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed notification.organization_authority_notice_requested command',
    );
    expect(log).toContain('must be an email address');
    expect(log).not.toContain(phone);
    expect(log).not.toContain(NAME);
    expect(log).not.toContain('tok_secret_value');
  });

  it('a staff change to a non-ADMIN: dead-lettered, and the log quotes neither the address nor the reason', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.staff_account_changed_requested',
      JSON.stringify(
        staffEnvelope({
          payload: staffPayload({
            reason: NAME,
            recipients: [{ userId: null, email: SELLER, role: 'SELLER' }],
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]);
    const log = lines.join('\n');
    expect(log).toContain('recipients[0]');
    expect(log).not.toContain(SELLER);
    expect(log).not.toContain(NAME);
  });

  it('a rejected recovery notice: the log quotes neither the addresses nor the objection token', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.account_recovery_notice_requested',
      JSON.stringify(
        recoveryEnvelope({
          payload: recoveryPayload({
            stage: 'EXPIRED',
            objectionLinkToken: 'tok_recovery_secret',
            recipients: [{ userId: null, email: BUYER, role: 'BUYER' }],
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]);
    const log = lines.join('\n');
    expect(log).toContain('must be one of REQUESTED, STOPPED');
    expect(log).not.toContain(BUYER);
    expect(log).not.toContain('tok_recovery_secret');
  });

  it('a rejected recovery result: the dead-letter log does not quote the address', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.account_recovery_result_requested',
      JSON.stringify(
        recoveryResultEnvelope({
          payload: recoveryResultPayload({
            recipientEmail: SELLER,
            result: NAME,
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]);
    const log = lines.join('\n');
    expect(log).toContain('must be one of COMPLETED, REJECTED');
    expect(log).not.toContain(SELLER);
    expect(log).not.toContain(NAME);
  });

  it('a rejected invitation: the dead-letter log quotes no address and no name', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.organization_invitation_requested',
      JSON.stringify(
        orgInvitationEnvelope({
          payload: orgInvitationPayload({
            recipientEmail: SELLER,
            organizationName: NAME,
            permissions: ['SIGN'],
          }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]);
    const log = lines.join('\n');
    expect(log).toContain('permissions[0] must be one of TRADE, ADMINISTER');
    expect(log).not.toContain(SELLER);
    expect(log).not.toContain(NAME);
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
  });

  it('a rejected lock-changed command: the dead-letter log quotes no address', async () => {
    const lines = captureLogs();
    const { deliver, nacks } = await harness(jest.fn());

    deliver(
      'notification-svc.notification.user_lock_changed_requested',
      JSON.stringify(
        lockEnvelope({
          payload: lockPayload({ recipientEmail: BUYER, action: SELLER }),
        }),
      ),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // dead-lettered at once, no retry
    const log = lines.join('\n');
    expect(log).toContain(
      'Malformed notification.user_lock_changed_requested command',
    );
    // The log line is JSON, so the quotes around the field name are escaped.
    expect(log).toContain('must be one of LOCKED, UNLOCKED');
    expect(log).not.toContain(BUYER);
    expect(log).not.toContain(SELLER);
    expect(log).not.toMatch(/[\w.+-]+@[\w-]+\.[\w.]+/);
  });

  it('a Level 1.5 waiting alert with OPERATOR_EMAIL unset: dead-lettered at once, the log names the variable', async () => {
    const lines = captureLogs();
    const sendMail = jest.fn().mockResolvedValue({});
    const { deliver, nacks } = await harness(sendMail, null);

    deliver(
      'notification-svc.notification.level1_5_assignment_waiting_requested',
      JSON.stringify(waitingEnvelope()),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // no retry: none could find an address
    expect(sendMail).not.toHaveBeenCalled();
    expect(lines.join('\n')).toContain(
      'OPERATOR_EMAIL is not set, so this operator alert has no recipient',
    );
  });

  it('an escrow leg alert with OPERATOR_EMAIL unset: dead-lettered at once, the log names the variable', async () => {
    const lines = captureLogs();
    const sendMail = jest.fn().mockResolvedValue({});
    const { deliver, nacks } = await harness(sendMail, null);

    deliver(
      'notification-svc.notification.escrow_leg_alert_requested',
      JSON.stringify(legAlertEnvelope()),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]); // no retry: none could find an address
    expect(sendMail).not.toHaveBeenCalled();
    expect(lines.join('\n')).toContain(
      'OPERATOR_EMAIL is not set, so this operator alert has no recipient',
    );
  });

  it.each([
    [
      'a remedy leg alert',
      'notification-svc.notification.escrow_remedy_leg_alert_requested',
      remedyLegAlertEnvelope,
    ],
    [
      'a remedy rejected alert',
      'notification-svc.notification.escrow_remedy_rejected_requested',
      remedyRejectedEnvelope,
    ],
  ])(
    '%s with OPERATOR_EMAIL unset: dead-lettered at once, the log names the variable',
    async (_case, queue, envelope) => {
      const lines = captureLogs();
      const sendMail = jest.fn().mockResolvedValue({});
      const { deliver, nacks } = await harness(sendMail, null);

      deliver(queue, JSON.stringify(envelope()));
      await jest.advanceTimersByTimeAsync(0);

      expect(nacks).toEqual([false]); // no retry: none could find an address
      expect(sendMail).not.toHaveBeenCalled();
      expect(lines.join('\n')).toContain(
        'OPERATOR_EMAIL is not set, so this operator alert has no recipient',
      );
    },
  );

  it('a malformed remedy rejected alert is dead-lettered without its reason in the log', async () => {
    const lines = captureLogs();
    const sendMail = jest.fn().mockResolvedValue({});
    const { deliver, nacks } = await harness(sendMail);
    const envelope = remedyRejectedEnvelope();
    const payload = envelope.payload as Record<string, unknown>;

    deliver(
      'notification-svc.notification.escrow_remedy_rejected_requested',
      JSON.stringify({
        ...envelope,
        payload: { ...payload, reason: REMEDY_REJECTED_REASON.repeat(7) },
      }),
    );
    await jest.advanceTimersByTimeAsync(0);

    expect(nacks).toEqual([false]);
    expect(sendMail).not.toHaveBeenCalled();
    const logged = lines.join('\n');
    expect(logged).toContain('must be 1 to 500 characters, got 595');
    expect(logged).not.toContain('Remedy legs total');
  });

  it('an unexpected error with personal data in its message is reduced to its code', async () => {
    const lines = captureLogs();
    const sendMail = jest.fn().mockResolvedValue({});
    const { deliver } = await harness(sendMail);
    // A bug elsewhere throwing a raw error that quotes an address.
    jest
      .spyOn(NotificationSender.prototype, 'send')
      .mockRejectedValue(
        Object.assign(new Error(`boom for ${BUYER}`), { code: 'EBUG' }),
      );

    deliver(
      'notification-svc.category.rejected',
      JSON.stringify({
        eventId: 'evt-bug-1',
        name: 'Ca Phe',
        proposedByEmail: BUYER,
        rejectionReason: 'Trung ten',
      }),
    );
    await jest.advanceTimersByTimeAsync(15_000);

    const log = lines.join('\n');
    expect(log).toContain('Unexpected failure (EBUG)');
    expect(log).not.toContain(BUYER);
  });
});
