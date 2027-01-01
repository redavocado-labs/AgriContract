import { Logger } from '@nestjs/common';
import {
  NonRetryableError,
  handleDelivery,
  type AmqpChannelLike,
  type AmqpMessageLike,
} from '@agricontract/eventing';
import type { Channel } from 'amqplib';
import {
  ClaimWaitAbortedError,
  DocumentFileMismatchError,
  FileNotReadyError,
  FileServiceRejectedError,
  OtsProofInvalidError,
  RecipientRoleRefusedError,
} from '../../application/notification-errors';
import {
  anchorCommand,
  anchorEnvelope,
  cancelCommand,
  proposalCommand,
  proposalEnvelope,
  replacementCommand,
  replacementEnvelope,
  evidenceCommand,
  evidenceEnvelope,
  activationFailedCommand,
  activationFailedEnvelope,
  cancelEnvelope,
  kycCommand,
  kycEnvelope,
  plotEvidenceCommand,
  plotEvidenceEnvelope,
  listingModerationCommand,
  listingModerationEnvelope,
  orgNoticeCommand,
  orgNoticeEnvelope,
  orgInvitationCommand,
  orgInvitationEnvelope,
  staffCommand,
  staffEnvelope,
  licenceCommand,
  licenceEnvelope,
  recoveryCommand,
  recoveryEnvelope,
  recoveryResultCommand,
  recoveryResultEnvelope,
  lockCommand,
  lockEnvelope,
  terminatedCommand,
  terminatedEnvelope,
  terminatedPayload,
  waitingCommand,
  waitingEnvelope,
  inspectorCommand,
  inspectorEnvelope,
  level2Command,
  level2Envelope,
  legAlertCommand,
  legAlertEnvelope,
  breachNoticeCommand,
  breachNoticeEnvelope,
  documentReadyCommand,
  documentReadyEnvelope,
  milestoneAnchorCommand,
  milestoneAnchorEnvelope,
  auditDigestCommand,
  auditDigestEnvelope,
  auditFailureCommand,
  auditFailureEnvelope,
  securityLockCommand,
  securityLockEnvelope,
  reconciliationCommand,
  reconciliationEnvelope,
  verifierKeyCommand,
  verifierKeyEnvelope,
  milestoneStatusCommand,
  milestoneStatusEnvelope,
  remedyFinalizedCommand,
  remedyFinalizedEnvelope,
  fundingCommand,
  fundingEnvelope,
  remedyLegAlertCommand,
  remedyLegAlertEnvelope,
  remedyRejectedCommand,
  remedyRejectedEnvelope,
} from '../../../test/support/commands';
import { commandRoutes, type CommandUseCases } from './command-routes';
import { legacyRoutes, type NotificationUseCases } from './legacy-routes';
import type { AmqpService, ChannelReadyCallback } from './amqp.provider';
import {
  DRAIN_TIMEOUT_MS,
  EVENT_RETRY,
  NotificationEventConsumer,
  QueueConsumer,
} from './notification-event.consumer';
import { queueNames } from './topology';

type OnMessage = (msg: AmqpMessageLike | null) => void;

/** amqplib channel stand-in: records consumers, acks, nacks and cancels. */
class FakeChannel {
  readonly consumers = new Map<string, OnMessage>();
  readonly acked: AmqpMessageLike[] = [];
  readonly nacked: Array<{ msg: AmqpMessageLike; requeue?: boolean }> = [];
  consume = jest.fn((queue: string, onMessage: OnMessage) => {
    this.consumers.set(queue, onMessage);
    return Promise.resolve({ consumerTag: `tag:${queue}` });
  });
  ack = jest.fn((msg: AmqpMessageLike) => void this.acked.push(msg));
  nack = jest.fn(
    (msg: AmqpMessageLike, _all?: boolean, requeue?: boolean) =>
      void this.nacked.push({ msg, requeue }),
  );
  cancel = jest.fn(() => Promise.resolve({}));

  deliver(queue: string, payload: unknown): AmqpMessageLike {
    const msg: AmqpMessageLike = {
      content: Buffer.from(
        typeof payload === 'string' ? payload : JSON.stringify(payload),
      ),
      fields: { routingKey: queue.replace('notification-svc.', '') },
    };
    const onMessage = this.consumers.get(queue);
    if (!onMessage) throw new Error(`no consumer on ${queue}`);
    onMessage(msg);
    return msg;
  }
}

const HANDLERS = [
  'contractAnchor',
  'activationCancelRequested',
  'contractActivationFailed',
  'contractTerminated',
  'userKycResult',
  'userLockChanged',
  'level15AssignmentWaiting',
  'level15InspectorAssignment',
  'level2CommissionRequested',
  'escrowLegAlert',
  'escrowRemedyLegAlert',
  'escrowRemedyRejected',
  'milestoneFundingStatus',
  'contractDocumentReady',
  'milestoneStatus',
  'breachNotice',
  'remedyFinalized',
  'milestoneAnchor',
  'auditDigest',
  'auditFailure',
  'securityLockChanged',
  'reconciliationMismatch',
  'verifierKeyAnchor',
  'mutualTerminationProposed',
  'mutualReplacementProposed',
  'evidenceDocumentRequest',
  'plotEvidenceRequested',
  'listingModeration',
  'organizationAuthorityNotice',
  'organizationInvitation',
  'staffAccountChanged',
  'inspectorLicenceReminder',
  'accountRecoveryNotice',
  'accountRecoveryResult',
  'categoryApproved',
  'categoryRejected',
] as const;

function setup() {
  const readyCallbacks: ChannelReadyCallback[] = [];
  const amqp = {
    onChannelReady: jest.fn((cb: ChannelReadyCallback) => {
      readyCallbacks.push(cb);
      return Promise.resolve();
    }),
  } as unknown as AmqpService;
  const service = Object.fromEntries(
    HANDLERS.map((h) => [
      h,
      jest.fn<Promise<void>, [Record<string, unknown>]>(() =>
        Promise.resolve(),
      ),
    ]),
  ) as Record<
    (typeof HANDLERS)[number],
    jest.Mock<Promise<void>, [Record<string, unknown>]>
  >;
  // Fake use cases: execute() is the mock, routed through the real route tables.
  const useCases = Object.fromEntries(
    HANDLERS.map((h) => [h, { execute: service[h] }]),
  ) as unknown as NotificationUseCases & CommandUseCases;
  const shutdownController = new AbortController();
  const consumer = new NotificationEventConsumer(
    amqp,
    legacyRoutes(useCases),
    commandRoutes(useCases),
    shutdownController,
  );
  const open = async (channel: FakeChannel) => {
    for (const cb of readyCallbacks) await cb(channel as unknown as Channel);
  };
  return { consumer, service, open, shutdownSignal: shutdownController.signal };
}

/** Lets the delivery promises chained by consumeEvents run. */
const flush = async () => {
  for (let i = 0; i < 10; i += 1) await new Promise((r) => setImmediate(r));
};

const PAYLOADS: Record<
  string,
  { handler: (typeof HANDLERS)[number]; payload: Record<string, unknown> }
> = {
  'notification-svc.category.approved': {
    handler: 'categoryApproved',
    payload: { eventId: 'e8', name: 'n', proposedByEmail: 'p@x.test' },
  },
  'notification-svc.category.rejected': {
    handler: 'categoryRejected',
    payload: {
      eventId: 'e9',
      name: 'n',
      proposedByEmail: 'p@x.test',
      rejectionReason: 'dup',
    },
  },
};

describe('NotificationEventConsumer', () => {
  let warn: jest.SpyInstance;

  beforeEach(() => {
    for (const level of ['log', 'error', 'debug'] as const) {
      jest.spyOn(Logger.prototype, level).mockImplementation(() => undefined);
    }
    warn = jest
      .spyOn(Logger.prototype, 'warn')
      .mockImplementation(() => undefined);
  });
  afterEach(() => jest.restoreAllMocks());

  it('registers through AmqpService.onChannelReady at startup', async () => {
    const { consumer } = setup();
    await consumer.onModuleInit();
    // consumers are attached only when a channel is ready
    expect(consumer.inFlightCount).toBe(0);
  });

  it('consumes every queue on every channel, again after a reconnect', async () => {
    const { consumer, open } = setup();
    await consumer.onModuleInit();
    const first = new FakeChannel();
    const second = new FakeChannel();

    await open(first);
    await open(second);

    for (const channel of [first, second]) {
      expect(channel.consume).toHaveBeenCalledTimes(queueNames().length);
      expect([...channel.consumers.keys()].sort()).toEqual(queueNames().sort());
      for (const call of channel.consume.mock.calls as unknown[][]) {
        expect(call[2]).toEqual({ noAck: false });
      }
    }
  });

  it.each(Object.entries(PAYLOADS))(
    '%s runs its handler with the parsed command and acks',
    async (queue, { handler, payload }) => {
      const { consumer, service, open } = setup();
      await consumer.onModuleInit();
      const channel = new FakeChannel();
      await open(channel);

      const msg = channel.deliver(queue, { ...payload, eventType: 'ignored' });
      await flush();

      expect(service[handler]).toHaveBeenCalledTimes(1);
      expect(service[handler].mock.calls[0][0]).toMatchObject({
        eventId: payload.eventId,
      });
      for (const other of HANDLERS.filter((h) => h !== handler)) {
        expect(service[other]).not.toHaveBeenCalled();
      }
      expect(channel.acked).toEqual([msg]);
      expect(channel.nacked).toEqual([]);
      expect(consumer.inFlightCount).toBe(0);
    },
  );

  /*
   * The Phase 2 commands are not in PAYLOADS: that table delivers every event
   * with `eventType: 'ignored'`, because a flat Phase 1 payload has no
   * envelope and its parser reads only the fields the template needs. A
   * command does have an envelope, and its eventType is part of the contract,
   * so the two cases below say what this queue does with it instead.
   */
  const ANCHOR_QUEUE =
    'notification-svc.notification.contract_anchor_requested';

  it('runs the anchor use case with the parsed command, recipients included, and acks', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(ANCHOR_QUEUE, anchorEnvelope());
    await flush();

    expect(service.contractAnchor).toHaveBeenCalledTimes(1);
    expect(service.contractAnchor.mock.calls[0][0]).toEqual(anchorCommand());
    for (const other of HANDLERS.filter((h) => h !== 'contractAnchor')) {
      expect(service[other]).not.toHaveBeenCalled();
    }
    expect(channel.acked).toEqual([msg]);
    expect(channel.nacked).toEqual([]);
  });

  it('runs the activation-cancel use case on its own queue, and acks', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.activation_cancel_requested',
      cancelEnvelope(),
    );
    await flush();

    expect(service.activationCancelRequested).toHaveBeenCalledTimes(1);
    expect(service.activationCancelRequested.mock.calls[0][0]).toEqual(
      cancelCommand(),
    );
    for (const other of HANDLERS.filter(
      (h) => h !== 'activationCancelRequested',
    )) {
      expect(service[other]).not.toHaveBeenCalled();
    }
    expect(channel.acked).toEqual([msg]);
    expect(channel.nacked).toEqual([]);
  });

  it('dead-letters an anchor command delivered to the activation-cancel queue', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    channel.deliver(
      'notification-svc.notification.activation_cancel_requested',
      anchorEnvelope(),
    );
    await flush();

    expect(service.activationCancelRequested).not.toHaveBeenCalled();
    expect(service.contractAnchor).not.toHaveBeenCalled();
    expect(channel.nacked).toHaveLength(1);
  });

  it('runs the activation-failed use case on its own queue, and acks', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.contract_activation_failed_requested',
      activationFailedEnvelope(),
    );
    await flush();

    expect(service.contractActivationFailed).toHaveBeenCalledTimes(1);
    expect(service.contractActivationFailed.mock.calls[0][0]).toEqual(
      activationFailedCommand(),
    );
    for (const other of HANDLERS.filter(
      (h) => h !== 'contractActivationFailed',
    )) {
      expect(service[other]).not.toHaveBeenCalled();
    }
    expect(channel.acked).toEqual([msg]);
    expect(channel.nacked).toEqual([]);
  });

  it('dead-letters an activation-cancel command delivered to the activation-failed queue', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    channel.deliver(
      'notification-svc.notification.contract_activation_failed_requested',
      cancelEnvelope(),
    );
    await flush();

    expect(service.contractActivationFailed).not.toHaveBeenCalled();
    expect(service.activationCancelRequested).not.toHaveBeenCalled();
    expect(channel.nacked).toHaveLength(1);
  });

  it.each([
    ['a withdrawn offer', { requestedBy: 'BUYER' }],
    ['an expired offer', { requestedBy: 'SYSTEM' }],
    [
      'a contract replaced by a new one (#984)',
      {
        terminationType: 'MUTUAL_REPLACEMENT',
        supersededByContractId: '3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f',
      },
    ],
  ])(
    'runs the contract-terminated use case for %s, and acks',
    async (_case, patch) => {
      const { consumer, service, open } = setup();
      await consumer.onModuleInit();
      const channel = new FakeChannel();
      await open(channel);

      const msg = channel.deliver(
        'notification-svc.notification.contract_terminated_requested',
        terminatedEnvelope({ payload: terminatedPayload(patch) }),
      );
      await flush();

      expect(service.contractTerminated).toHaveBeenCalledTimes(1);
      expect(service.contractTerminated.mock.calls[0][0]).toEqual({
        ...terminatedCommand(),
        ...patch,
      });
      for (const other of HANDLERS.filter((h) => h !== 'contractTerminated')) {
        expect(service[other]).not.toHaveBeenCalled();
      }
      expect(channel.acked).toEqual([msg]);
      expect(channel.nacked).toEqual([]);
    },
  );

  it.each([
    [
      'a breach termination with no party at fault',
      { terminationType: 'TERMINATION_FOR_BREACH' },
    ],
    [
      'a replacement that does not name the new contract',
      { terminationType: 'MUTUAL_REPLACEMENT' },
    ],
  ])(
    'dead-letters %s at once, unsent, instead of acking it',
    async (_case, patch) => {
      const { consumer, service, open } = setup();
      await consumer.onModuleInit();
      const channel = new FakeChannel();
      await open(channel);

      const msg = channel.deliver(
        'notification-svc.notification.contract_terminated_requested',
        terminatedEnvelope({ payload: terminatedPayload(patch) }),
      );
      await flush();

      expect(service.contractTerminated).not.toHaveBeenCalled();
      expect(channel.nacked).toEqual([{ msg, requeue: false }]);
      expect(channel.acked).toEqual([]);
    },
  );

  it('runs the KYC-result use case on its own queue, and acks', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.user_kyc_result_requested',
      kycEnvelope(),
    );
    await flush();

    expect(service.userKycResult).toHaveBeenCalledTimes(1);
    expect(service.userKycResult.mock.calls[0][0]).toEqual(kycCommand());
    for (const other of HANDLERS.filter((h) => h !== 'userKycResult')) {
      expect(service[other]).not.toHaveBeenCalled();
    }
    expect(channel.acked).toEqual([msg]);
    expect(channel.nacked).toEqual([]);
  });

  it('runs the lock-changed use case on its own queue, and acks', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.user_lock_changed_requested',
      lockEnvelope(),
    );
    await flush();

    expect(service.userLockChanged).toHaveBeenCalledTimes(1);
    expect(service.userLockChanged.mock.calls[0][0]).toEqual(lockCommand());
    for (const other of HANDLERS.filter((h) => h !== 'userLockChanged')) {
      expect(service[other]).not.toHaveBeenCalled();
    }
    expect(channel.acked).toEqual([msg]);
    expect(channel.nacked).toEqual([]);
  });

  it('dead-letters a KYC-result command delivered to the lock-changed queue', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    channel.deliver(
      'notification-svc.notification.user_lock_changed_requested',
      kycEnvelope(),
    );
    await flush();

    expect(service.userLockChanged).not.toHaveBeenCalled();
    expect(service.userKycResult).not.toHaveBeenCalled();
    expect(channel.nacked).toHaveLength(1);
  });

  it('runs the Level 1.5 waiting use case on its own queue, and acks', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.level1_5_assignment_waiting_requested',
      waitingEnvelope(),
    );
    await flush();

    expect(service.level15AssignmentWaiting).toHaveBeenCalledTimes(1);
    expect(service.level15AssignmentWaiting.mock.calls[0][0]).toEqual(
      waitingCommand(),
    );
    for (const other of HANDLERS.filter(
      (h) => h !== 'level15AssignmentWaiting',
    )) {
      expect(service[other]).not.toHaveBeenCalled();
    }
    expect(channel.acked).toEqual([msg]);
    expect(channel.nacked).toEqual([]);
  });

  it('runs the Level 1.5 inspector use case on its own queue, and acks', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.level1_5_inspector_assignment_requested',
      inspectorEnvelope(),
    );
    await flush();

    expect(service.level15InspectorAssignment).toHaveBeenCalledTimes(1);
    expect(service.level15InspectorAssignment.mock.calls[0][0]).toEqual(
      inspectorCommand(),
    );
    for (const other of HANDLERS.filter(
      (h) => h !== 'level15InspectorAssignment',
    )) {
      expect(service[other]).not.toHaveBeenCalled();
    }
    expect(channel.acked).toEqual([msg]);
    expect(channel.nacked).toEqual([]);
  });

  it('runs the escrow leg alert use case on its own queue, and acks', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.escrow_leg_alert_requested',
      legAlertEnvelope(),
    );
    await flush();

    expect(service.escrowLegAlert).toHaveBeenCalledTimes(1);
    expect(service.escrowLegAlert.mock.calls[0][0]).toEqual(legAlertCommand());
    for (const other of HANDLERS.filter((h) => h !== 'escrowLegAlert')) {
      expect(service[other]).not.toHaveBeenCalled();
    }
    expect(channel.acked).toEqual([msg]);
    expect(channel.nacked).toEqual([]);
  });

  it.each([
    [
      'milestoneAnchor',
      'notification-svc.notification.milestone_anchor_requested',
      milestoneAnchorEnvelope,
      milestoneAnchorCommand,
    ],
    [
      'auditDigest',
      'notification-svc.notification.audit_digest_requested',
      auditDigestEnvelope,
      auditDigestCommand,
    ],
    [
      'auditFailure',
      'notification-svc.notification.audit_failure_requested',
      auditFailureEnvelope,
      auditFailureCommand,
    ],
    [
      'securityLockChanged',
      'notification-svc.notification.security_lock_changed_requested',
      securityLockEnvelope,
      securityLockCommand,
    ],
    [
      'reconciliationMismatch',
      'notification-svc.notification.reconciliation_mismatch_requested',
      reconciliationEnvelope,
      reconciliationCommand,
    ],
    [
      'verifierKeyAnchor',
      'notification-svc.notification.verifier_key_anchor_requested',
      verifierKeyEnvelope,
      verifierKeyCommand,
    ],
    [
      'milestoneStatus',
      'notification-svc.notification.milestone_status_requested',
      milestoneStatusEnvelope,
      milestoneStatusCommand,
    ],
    [
      'breachNotice',
      'notification-svc.notification.breach_notice_requested',
      breachNoticeEnvelope,
      breachNoticeCommand,
    ],
    [
      'remedyFinalized',
      'notification-svc.notification.remedy_finalized_requested',
      remedyFinalizedEnvelope,
      remedyFinalizedCommand,
    ],
    [
      'contractDocumentReady',
      'notification-svc.notification.contract_document_ready_requested',
      documentReadyEnvelope,
      documentReadyCommand,
    ],
    [
      'milestoneFundingStatus',
      'notification-svc.notification.milestone_funding_status_requested',
      fundingEnvelope,
      fundingCommand,
    ],
    [
      'escrowRemedyLegAlert',
      'notification-svc.notification.escrow_remedy_leg_alert_requested',
      remedyLegAlertEnvelope,
      remedyLegAlertCommand,
    ],
    [
      'escrowRemedyRejected',
      'notification-svc.notification.escrow_remedy_rejected_requested',
      remedyRejectedEnvelope,
      remedyRejectedCommand,
    ],
    [
      'mutualTerminationProposed',
      'notification-svc.notification.mutual_termination_proposed_requested',
      proposalEnvelope,
      proposalCommand,
    ],
    [
      'mutualReplacementProposed',
      'notification-svc.notification.mutual_replacement_proposed_requested',
      replacementEnvelope,
      replacementCommand,
    ],
    [
      'evidenceDocumentRequest',
      'notification-svc.notification.evidence_document_request_requested',
      evidenceEnvelope,
      evidenceCommand,
    ],
    [
      'plotEvidenceRequested',
      'notification-svc.notification.plot_evidence_requested',
      plotEvidenceEnvelope,
      plotEvidenceCommand,
    ],
    [
      'listingModeration',
      'notification-svc.notification.listing_moderation_requested',
      listingModerationEnvelope,
      listingModerationCommand,
    ],
    [
      'organizationAuthorityNotice',
      'notification-svc.notification.organization_authority_notice_requested',
      orgNoticeEnvelope,
      orgNoticeCommand,
    ],
    [
      'organizationInvitation',
      'notification-svc.notification.organization_invitation_requested',
      orgInvitationEnvelope,
      orgInvitationCommand,
    ],
    [
      'staffAccountChanged',
      'notification-svc.notification.staff_account_changed_requested',
      staffEnvelope,
      staffCommand,
    ],
    [
      'inspectorLicenceReminder',
      'notification-svc.notification.inspector_licence_reminder_requested',
      licenceEnvelope,
      licenceCommand,
    ],
    [
      'accountRecoveryNotice',
      'notification-svc.notification.account_recovery_notice_requested',
      recoveryEnvelope,
      recoveryCommand,
    ],
    [
      'accountRecoveryResult',
      'notification-svc.notification.account_recovery_result_requested',
      recoveryResultEnvelope,
      recoveryResultCommand,
    ],
    [
      'level2CommissionRequested',
      'notification-svc.notification.level2_commission_requested',
      level2Envelope,
      level2Command,
    ],
  ] as const)(
    'runs the %s use case on its own queue, and acks',
    async (handler, queue, envelope, command) => {
      const { consumer, service, open } = setup();
      await consumer.onModuleInit();
      const channel = new FakeChannel();
      await open(channel);

      const msg = channel.deliver(queue, envelope());
      await flush();

      expect(service[handler]).toHaveBeenCalledTimes(1);
      expect(service[handler].mock.calls[0][0]).toEqual(command());
      for (const other of HANDLERS.filter((h) => h !== handler)) {
        expect(service[other]).not.toHaveBeenCalled();
      }
      expect(channel.acked).toEqual([msg]);
      expect(channel.nacked).toEqual([]);
    },
  );

  it.each([
    [
      'a deposit leg alert on the remedy leg alert queue',
      'notification-svc.notification.escrow_remedy_leg_alert_requested',
      legAlertEnvelope,
    ],
    [
      'a remedy leg alert on the remedy rejected queue',
      'notification-svc.notification.escrow_remedy_rejected_requested',
      remedyLegAlertEnvelope,
    ],
    [
      'a remedy rejected alert on the deposit leg alert queue',
      'notification-svc.notification.escrow_leg_alert_requested',
      remedyRejectedEnvelope,
    ],
    [
      'an activation-cancel command on the termination proposal queue',
      'notification-svc.notification.mutual_termination_proposed_requested',
      cancelEnvelope,
    ],
    [
      'a termination proposal on the activation-cancel queue',
      'notification-svc.notification.activation_cancel_requested',
      proposalEnvelope,
    ],
    [
      'a termination proposal on the replacement proposal queue',
      'notification-svc.notification.mutual_replacement_proposed_requested',
      proposalEnvelope,
    ],
    [
      'an audit digest on the evidence document request queue',
      'notification-svc.notification.evidence_document_request_requested',
      auditDigestEnvelope,
    ],
    [
      'a KYC-result command on the plot evidence queue',
      'notification-svc.notification.plot_evidence_requested',
      kycEnvelope,
    ],
    [
      'a plot evidence command on the KYC-result queue',
      'notification-svc.notification.user_kyc_result_requested',
      plotEvidenceEnvelope,
    ],
    [
      'a plot evidence command on the listing moderation queue',
      'notification-svc.notification.listing_moderation_requested',
      plotEvidenceEnvelope,
    ],
    [
      'a listing moderation command on the plot evidence queue',
      'notification-svc.notification.plot_evidence_requested',
      listingModerationEnvelope,
    ],
    [
      'an invitation on the authority notice queue',
      'notification-svc.notification.organization_authority_notice_requested',
      orgInvitationEnvelope,
    ],
    [
      'an authority notice on the invitation queue',
      'notification-svc.notification.organization_invitation_requested',
      orgNoticeEnvelope,
    ],
    [
      'a licence reminder on the staff account queue',
      'notification-svc.notification.staff_account_changed_requested',
      licenceEnvelope,
    ],
    [
      'a recovery notice on the licence reminder queue',
      'notification-svc.notification.inspector_licence_reminder_requested',
      recoveryEnvelope,
    ],
    [
      'a staff account change on the recovery notice queue',
      'notification-svc.notification.account_recovery_notice_requested',
      staffEnvelope,
    ],
    [
      'a recovery notice on the recovery result queue',
      'notification-svc.notification.account_recovery_result_requested',
      recoveryEnvelope,
    ],
    [
      'a recovery result on the recovery notice queue',
      'notification-svc.notification.account_recovery_notice_requested',
      recoveryResultEnvelope,
    ],
    [
      'a Level 1.5 inspector command on the Level 2 commission queue',
      'notification-svc.notification.level2_commission_requested',
      inspectorEnvelope,
    ],
    [
      'a Level 2 commission on the Level 1.5 inspector queue',
      'notification-svc.notification.level1_5_inspector_assignment_requested',
      level2Envelope,
    ],
  ] as const)('dead-letters %s', async (_case, queue, envelope) => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(queue, envelope());
    await flush();

    for (const handler of HANDLERS) {
      expect(service[handler]).not.toHaveBeenCalled();
    }
    expect(channel.nacked).toEqual([{ msg, requeue: false }]);
  });

  it.each([
    [
      'a PDF that does not hash to documentFileHash',
      new DocumentFileMismatchError('e1', 'f1'),
      [{ requeue: false }],
    ],
    [
      'a read file-service refuses for good',
      new FileServiceRejectedError('f1', 'HTTP_401'),
      [{ requeue: false }],
    ],
  ])(
    'dead-letters the document-ready email at once on %s',
    async (_case, error, nacks) => {
      const { consumer, service, open } = setup();
      service.contractDocumentReady.mockRejectedValue(error);
      await consumer.onModuleInit();
      const channel = new FakeChannel();
      await open(channel);

      const msg = channel.deliver(
        'notification-svc.notification.contract_document_ready_requested',
        documentReadyEnvelope(),
      );
      await flush();

      expect(channel.nacked).toEqual(nacks.map((n) => ({ msg, ...n })));
      expect(channel.acked).toEqual([]);
    },
  );

  it.each([
    [
      'auditDigest',
      'notification-svc.notification.audit_digest_requested',
      auditDigestEnvelope,
    ],
    [
      'auditFailure',
      'notification-svc.notification.audit_failure_requested',
      auditFailureEnvelope,
    ],
    [
      'securityLockChanged',
      'notification-svc.notification.security_lock_changed_requested',
      securityLockEnvelope,
    ],
    [
      'reconciliationMismatch',
      'notification-svc.notification.reconciliation_mismatch_requested',
      reconciliationEnvelope,
    ],
  ] as const)(
    'dead-letters a %s command naming a role it may not reach at once',
    async (handler, queue, envelope) => {
      const { consumer, service, open } = setup();
      service[handler].mockRejectedValue(
        new RecipientRoleRefusedError('e1', 'x', 0, 'BUYER', ['ADMIN']),
      );
      await consumer.onModuleInit();
      const channel = new FakeChannel();
      await open(channel);

      const msg = channel.deliver(queue, envelope());
      await flush();

      expect(service[handler]).toHaveBeenCalledTimes(1);
      expect(channel.nacked).toEqual([{ msg, requeue: false }]);
      expect(channel.acked).toEqual([]);
    },
  );

  it.each([
    [
      'a security lock email on the reconciliation queue',
      'notification-svc.notification.reconciliation_mismatch_requested',
      securityLockEnvelope,
    ],
    [
      'an audit failure alert on the digest queue',
      'notification-svc.notification.audit_digest_requested',
      auditFailureEnvelope,
    ],
    [
      'a key fingerprint email on the security lock queue',
      'notification-svc.notification.security_lock_changed_requested',
      verifierKeyEnvelope,
    ],
  ] as const)(
    'dead-letters %s, calling no use case',
    async (_case, queue, envelope) => {
      const { consumer, service, open } = setup();
      await consumer.onModuleInit();
      const channel = new FakeChannel();
      await open(channel);

      const msg = channel.deliver(queue, envelope());
      await flush();

      for (const handler of HANDLERS) {
        expect(service[handler]).not.toHaveBeenCalled();
      }
      expect(channel.nacked).toEqual([{ msg, requeue: false }]);
    },
  );

  it('dead-letters a milestone anchor whose proof is not usable at once', async () => {
    const { consumer, service, open } = setup();
    service.milestoneAnchor.mockRejectedValue(
      new OtsProofInvalidError('e1', 'not strict base64'),
    );
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.milestone_anchor_requested',
      milestoneAnchorEnvelope(),
    );
    await flush();

    expect(channel.nacked).toEqual([{ msg, requeue: false }]);
    expect(channel.acked).toEqual([]);
  });

  it('keeps a not-READY document retryable: the route rethrows it unchanged, not as NonRetryableError', async () => {
    const execute = jest.fn().mockRejectedValue(new FileNotReadyError('f1'));
    const routes = commandRoutes({
      contractDocumentReady: { execute },
    } as unknown as CommandUseCases);

    await expect(
      routes['notification.contract_document_ready_requested'](
        Buffer.from(JSON.stringify(documentReadyEnvelope())),
      ),
    ).rejects.toBeInstanceOf(FileNotReadyError);
    expect(execute).toHaveBeenCalledTimes(1);
  });

  it('dead-letters a Level 1.5 waiting alert delivered to the escrow leg alert queue', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.escrow_leg_alert_requested',
      waitingEnvelope(),
    );
    await flush();

    expect(service.escrowLegAlert).not.toHaveBeenCalled();
    expect(service.level15AssignmentWaiting).not.toHaveBeenCalled();
    expect(channel.nacked).toEqual([{ msg, requeue: false }]);
  });

  it('dead-letters a waiting alert delivered to the Level 1.5 inspector queue', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.level1_5_inspector_assignment_requested',
      waitingEnvelope(),
    );
    await flush();

    expect(service.level15InspectorAssignment).not.toHaveBeenCalled();
    expect(service.level15AssignmentWaiting).not.toHaveBeenCalled();
    expect(channel.nacked).toEqual([{ msg, requeue: false }]);
  });

  it('dead-letters a lock-changed command delivered to the Level 1.5 waiting queue', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver(
      'notification-svc.notification.level1_5_assignment_waiting_requested',
      lockEnvelope(),
    );
    await flush();

    expect(service.level15AssignmentWaiting).not.toHaveBeenCalled();
    expect(service.userLockChanged).not.toHaveBeenCalled();
    expect(channel.nacked).toEqual([{ msg, requeue: false }]);
  });

  it('dead-letters a contract command delivered to the KYC-result queue', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    channel.deliver(
      'notification-svc.notification.user_kyc_result_requested',
      cancelEnvelope(),
    );
    await flush();

    expect(service.userKycResult).not.toHaveBeenCalled();
    expect(service.activationCancelRequested).not.toHaveBeenCalled();
    expect(channel.nacked).toHaveLength(1);
  });

  it('dead-letters a command whose eventType is not this queue’s, without calling the handler', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    channel.deliver(
      ANCHOR_QUEUE,
      anchorEnvelope({
        eventType: 'notification.contract_terminated_requested',
      }),
    );
    await flush();

    expect(service.contractAnchor).not.toHaveBeenCalled();
    expect(channel.nacked).toHaveLength(1);
    expect(channel.acked).toEqual([]);
  });

  it('dead-letters a malformed payload at once, without calling the handler', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);

    const msg = channel.deliver('notification-svc.category.rejected', '{oops');
    await flush();

    expect(service.categoryRejected).not.toHaveBeenCalled();
    expect(channel.nacked).toEqual([{ msg, requeue: false }]);
    expect(channel.acked).toEqual([]);
  });

  it('on shutdown cancels every consumer, then waits for in-flight messages', async () => {
    const { consumer, service, open } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);
    let finish!: () => void;
    service.categoryApproved.mockImplementation(
      () => new Promise<void>((resolve) => (finish = resolve)),
    );

    const msg = channel.deliver(
      'notification-svc.category.approved',
      PAYLOADS['notification-svc.category.approved'].payload,
    );
    await flush();
    expect(consumer.inFlightCount).toBe(1);

    let drained = false;
    const shutdown = consumer
      .beforeApplicationShutdown()
      .then(() => (drained = true));
    await flush();

    expect(channel.cancel).toHaveBeenCalledTimes(queueNames().length);
    expect(channel.cancel).toHaveBeenCalledWith(
      'tag:notification-svc.category.approved',
    );
    expect(drained).toBe(false); // still waiting for the message
    expect(channel.acked).toEqual([]);

    finish();
    await shutdown;

    expect(channel.acked).toEqual([msg]);
    expect(consumer.inFlightCount).toBe(0);
  });

  it('drains for 40s: above the 30s SMTP socket timeout, below the 60s compose stop_grace_period', () => {
    expect(DRAIN_TIMEOUT_MS).toBe(40_000);
  });

  describe('drain timing (fake timers)', () => {
    beforeEach(() => jest.useFakeTimers());
    afterEach(() => jest.useRealTimers());

    /** One category.approved message in flight whose handler runs until `finish()`. */
    async function oneInFlight() {
      const { consumer, service, open } = setup();
      await consumer.onModuleInit();
      const channel = new FakeChannel();
      await open(channel);
      let finish!: () => void;
      service.categoryApproved.mockImplementation(
        () => new Promise<void>((resolve) => (finish = resolve)),
      );
      const msg = channel.deliver(
        'notification-svc.category.approved',
        PAYLOADS['notification-svc.category.approved'].payload,
      );
      await jest.advanceTimersByTimeAsync(0);
      let drained = false;
      const shutdown = consumer
        .beforeApplicationShutdown()
        .then(() => (drained = true));
      return {
        consumer,
        channel,
        msg,
        shutdown,
        finish: () => finish(),
        drained: () => drained,
      };
    }

    it('returns as soon as the last message is acked, long before the timeout', async () => {
      const { channel, msg, shutdown, finish, drained } = await oneInFlight();

      await jest.advanceTimersByTimeAsync(25_000); // e.g. a slow SMTP send
      expect(drained()).toBe(false);

      finish();
      await jest.advanceTimersByTimeAsync(0);
      await shutdown;

      expect(drained()).toBe(true);
      expect(channel.acked).toEqual([msg]);
      expect(warn).not.toHaveBeenCalledWith(
        expect.stringContaining('still in flight'),
      );
    });

    it('stops waiting after exactly the drain timeout and leaves the message unacked', async () => {
      const { consumer, channel, shutdown, drained } = await oneInFlight();

      await jest.advanceTimersByTimeAsync(DRAIN_TIMEOUT_MS - 1);
      expect(drained()).toBe(false);

      await jest.advanceTimersByTimeAsync(1);
      await shutdown;

      // Neither acked nor nacked: the channel closes next (AmqpService) and
      // the broker redelivers the message.
      expect(channel.acked).toEqual([]);
      expect(channel.nacked).toEqual([]);
      expect(consumer.inFlightCount).toBe(1);
      expect(warn).toHaveBeenCalledWith(
        expect.stringContaining('still in flight after 40000ms'),
      );
    });
  });

  it('does not attach to a channel that opens during shutdown', async () => {
    const { consumer, open } = setup();
    await consumer.onModuleInit();
    await consumer.beforeApplicationShutdown();

    const late = new FakeChannel();
    await open(late);

    expect(late.consume).not.toHaveBeenCalled();
  });
});

describe('NotificationEventConsumer at shutdown: no new attempt starts (fake timers)', () => {
  const QUEUE = 'notification-svc.category.rejected';
  const PAYLOAD = PAYLOADS[QUEUE].payload;
  let log: jest.SpyInstance;

  beforeEach(() => {
    jest.useFakeTimers();
    for (const level of ['warn', 'error', 'debug'] as const) {
      jest.spyOn(Logger.prototype, level).mockImplementation(() => undefined);
    }
    log = jest
      .spyOn(Logger.prototype, 'log')
      .mockImplementation(() => undefined);
  });
  afterEach(() => {
    jest.useRealTimers();
    jest.restoreAllMocks();
  });

  async function started() {
    const { consumer, service, open, shutdownSignal } = setup();
    await consumer.onModuleInit();
    const channel = new FakeChannel();
    await open(channel);
    let drained = false;
    const shutdown = () => {
      const done = consumer
        .beforeApplicationShutdown()
        .then(() => (drained = true));
      return done;
    };
    return {
      consumer,
      channel,
      handler: service.categoryRejected,
      shutdown,
      shutdownSignal,
      drained: () => drained,
    };
  }

  it('an attempt running when shutdown begins finishes and is acked', async () => {
    const { consumer, channel, handler, shutdown, drained } = await started();
    let finish!: () => void;
    handler.mockImplementationOnce(
      () => new Promise<void>((resolve) => (finish = resolve)),
    );
    const msg = channel.deliver(QUEUE, PAYLOAD);
    await jest.advanceTimersByTimeAsync(0);

    const done = shutdown();
    await jest.advanceTimersByTimeAsync(5_000);
    expect(drained()).toBe(false);
    finish();
    await jest.advanceTimersByTimeAsync(0);
    await done;

    expect(handler).toHaveBeenCalledTimes(1);
    expect(channel.acked).toEqual([msg]);
    expect(consumer.parkedCount).toBe(0);
  });

  it('an attempt running when shutdown begins that fails for good is nacked to the DLQ as usual', async () => {
    const { channel, handler, shutdown } = await started();
    let fail!: (err: Error) => void;
    handler.mockImplementationOnce(
      () => new Promise<void>((_resolve, reject) => (fail = reject)),
    );
    const msg = channel.deliver(QUEUE, PAYLOAD);
    await jest.advanceTimersByTimeAsync(0);

    const done = shutdown();
    fail(new NonRetryableError('bad payload'));
    await jest.advanceTimersByTimeAsync(0);
    await done;

    expect(channel.nacked).toEqual([{ msg, requeue: false }]);
  });

  it('the retry after a failed attempt is parked: handler not called again, no ack, no nack, drain does not wait for it', async () => {
    const { consumer, channel, handler, shutdown, drained } = await started();
    let fail!: (err: Error) => void;
    handler.mockImplementationOnce(
      () => new Promise<void>((_resolve, reject) => (fail = reject)),
    );
    channel.deliver(QUEUE, PAYLOAD);
    await jest.advanceTimersByTimeAsync(0);

    const done = shutdown();
    fail(new Error('SMTP down')); // retryable: handleDelivery sleeps 5s, then tries again
    await jest.advanceTimersByTimeAsync(4_999);
    expect(drained()).toBe(false); // still in its backoff
    await jest.advanceTimersByTimeAsync(1);
    await done;

    expect(drained()).toBe(true); // after 5s, not the 40s drain timeout
    expect(handler).toHaveBeenCalledTimes(1);
    expect(channel.acked).toEqual([]);
    expect(channel.nacked).toEqual([]);
    expect(consumer.inFlightCount).toBe(1);
    expect(consumer.parkedCount).toBe(1);
    expect(log).toHaveBeenCalledWith(
      '1 message(s) not retried during shutdown; they stay unacked and will be redelivered',
    );

    // Nothing happens later either: no further attempt, never settled.
    await jest.advanceTimersByTimeAsync(10 * DRAIN_TIMEOUT_MS);
    expect(handler).toHaveBeenCalledTimes(1);
    expect(channel.acked).toEqual([]);
    expect(channel.nacked).toEqual([]);
  });

  it('a message already in its backoff when shutdown begins is parked when the backoff ends', async () => {
    const { consumer, channel, handler, shutdown } = await started();
    handler.mockRejectedValueOnce(new Error('SMTP down'));
    channel.deliver(QUEUE, PAYLOAD);
    await jest.advanceTimersByTimeAsync(2_000); // attempt 1 failed, 2s into the 5s backoff

    const done = shutdown();
    await jest.advanceTimersByTimeAsync(3_000);
    await done;

    expect(handler).toHaveBeenCalledTimes(1);
    expect(consumer.parkedCount).toBe(1);
    expect(channel.acked).toEqual([]);
    expect(channel.nacked).toEqual([]);
  });

  it('a delivery reaching the consumer after shutdown began is parked without running', async () => {
    const { consumer, channel, handler, shutdown } = await started();
    const done = shutdown(); // consumers are being cancelled

    channel.deliver(QUEUE, PAYLOAD);
    await jest.advanceTimersByTimeAsync(0);
    await done;

    expect(handler).not.toHaveBeenCalled();
    expect(consumer.parkedCount).toBe(1);
    expect(channel.acked).toEqual([]);
    expect(channel.nacked).toEqual([]);
  });

  it("a message waiting for another delivery's claim is parked at once: the wait ends, no ack, no nack", async () => {
    const { consumer, channel, handler, shutdown, shutdownSignal, drained } =
      await started();
    // NotificationSender's claim wait: ends with ClaimWaitAbortedError when the signal aborts.
    handler.mockImplementationOnce(
      () =>
        new Promise<void>((_resolve, reject) =>
          shutdownSignal.addEventListener('abort', () =>
            reject(new ClaimWaitAbortedError('e1')),
          ),
        ),
    );
    channel.deliver(QUEUE, PAYLOAD);
    await jest.advanceTimersByTimeAsync(0);

    const done = shutdown();
    await jest.advanceTimersByTimeAsync(0);
    await done;

    expect(shutdownSignal.aborted).toBe(true);
    expect(drained()).toBe(true); // at once, not after the 40s drain timeout
    expect(consumer.parkedCount).toBe(1);
    expect(channel.acked).toEqual([]);
    expect(channel.nacked).toEqual([]);

    await jest.advanceTimersByTimeAsync(10 * DRAIN_TIMEOUT_MS);
    expect(handler).toHaveBeenCalledTimes(1);
    expect(channel.acked).toEqual([]);
    expect(channel.nacked).toEqual([]);
  });

  it('waits for a running send next to a parked message, and on timeout leaves both unacked', async () => {
    const { consumer, channel, handler, shutdown, drained } = await started();
    handler
      .mockRejectedValueOnce(new Error('SMTP down')) // message 1: will be parked
      .mockImplementationOnce(() => new Promise<void>(() => undefined)); // message 2: send hangs
    channel.deliver(QUEUE, { ...PAYLOAD, eventId: 'e-park' });
    channel.deliver(QUEUE, { ...PAYLOAD, eventId: 'e-hang' });
    await jest.advanceTimersByTimeAsync(0);

    const done = shutdown();
    await jest.advanceTimersByTimeAsync(5_000);
    expect(consumer.parkedCount).toBe(1);
    expect(drained()).toBe(false); // message 2 is still sending

    await jest.advanceTimersByTimeAsync(DRAIN_TIMEOUT_MS - 5_000);
    await done;

    expect(consumer.inFlightCount).toBe(2);
    expect(channel.acked).toEqual([]);
    expect(channel.nacked).toEqual([]);
  });
});

describe('delivery handling of a QueueConsumer (eventing handleDelivery)', () => {
  function recordingChannel() {
    const calls = { acks: 0, nacks: [] as Array<boolean | undefined> };
    const channel: AmqpChannelLike = {
      consume: () => Promise.resolve({ consumerTag: 't' }),
      ack: () => void (calls.acks += 1),
      nack: (_msg, _all, requeue) => void calls.nacks.push(requeue),
    };
    return { channel, calls };
  }
  const msg: AmqpMessageLike = { content: Buffer.from('{}'), fields: {} };
  const silent = { debug() {}, info() {}, warn() {}, error() {} };

  it('retries a transient error 3 times with 5s/10s backoff, then nacks without requeue', async () => {
    const { channel, calls } = recordingChannel();
    const handle = jest.fn(() => Promise.reject(new Error('SMTP down')));
    const sleeps: number[] = [];

    const result = await handleDelivery(msg, {
      channel,
      queue: 'q',
      consumer: new QueueConsumer('notification.test', handle),
      ...EVENT_RETRY,
      logger: silent,
      sleep: (ms) => {
        sleeps.push(ms);
        return Promise.resolve();
      },
    });

    expect(result).toBe('DEAD_LETTERED');
    expect(handle).toHaveBeenCalledTimes(3);
    expect(sleeps).toEqual([5000, 10000]);
    expect(calls).toEqual({ acks: 0, nacks: [false] });
  });

  it('nacks a NonRetryableError at once, without retrying', async () => {
    const { channel, calls } = recordingChannel();
    const handle = jest.fn(() =>
      Promise.reject(new NonRetryableError('Malformed payload')),
    );
    const sleep = jest.fn(() => Promise.resolve());

    const result = await handleDelivery(msg, {
      channel,
      queue: 'q',
      consumer: new QueueConsumer('notification.test', handle),
      logger: silent,
      sleep,
    });

    expect(result).toBe('DEAD_LETTERED');
    expect(handle).toHaveBeenCalledTimes(1);
    expect(sleep).not.toHaveBeenCalled();
    expect(calls).toEqual({ acks: 0, nacks: [false] });
  });

  it('acks after a transient error that succeeds on retry', async () => {
    const { channel, calls } = recordingChannel();
    const handle = jest
      .fn<Promise<void>, [Buffer]>()
      .mockRejectedValueOnce(new Error('deadlock'))
      .mockResolvedValueOnce(undefined);

    const result = await handleDelivery(msg, {
      channel,
      queue: 'q',
      consumer: new QueueConsumer('notification.test', handle),
      logger: silent,
      sleep: () => Promise.resolve(),
    });

    expect(result).toBe('ACK_PROCESSED');
    expect(calls).toEqual({ acks: 1, nacks: [] });
  });
});
