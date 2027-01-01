import {
  RETIRED_QUEUES,
  STAFF_ACCOUNT_QUEUE,
  consumedQueues,
  declareTopology,
  dlqNames,
  queueNames,
  type TopologyChannel,
} from './topology';

/** Records every declaration instead of talking to a broker. */
function recordingChannel() {
  const exchanges: unknown[][] = [];
  const queues: unknown[][] = [];
  const bindings: unknown[][] = [];
  const deleted: string[] = [];
  const channel = {
    assertExchange: (...args: unknown[]) => {
      exchanges.push(args);
      return Promise.resolve({ exchange: args[0] });
    },
    assertQueue: (...args: unknown[]) => {
      queues.push(args);
      return Promise.resolve({ queue: args[0] });
    },
    bindQueue: (...args: unknown[]) => {
      bindings.push(args);
      return Promise.resolve({});
    },
    deleteQueue: (queue: string) => {
      deleted.push(queue);
      return Promise.resolve({ messageCount: 0 });
    },
  } as unknown as TopologyChannel;
  return { channel, exchanges, queues, bindings, deleted };
}

const EXPECTED_QUEUES = [
  // Phase 2 commands, on the publisher's exchange.
  'notification-svc.notification.contract_anchor_requested',
  'notification-svc.notification.activation_cancel_requested',
  'notification-svc.notification.contract_activation_failed_requested',
  'notification-svc.notification.contract_terminated_requested',
  'notification-svc.notification.milestone_funding_status_requested',
  'notification-svc.notification.contract_document_ready_requested',
  'notification-svc.notification.milestone_status_requested',
  'notification-svc.notification.breach_notice_requested',
  'notification-svc.notification.remedy_finalized_requested',
  'notification-svc.notification.mutual_termination_proposed_requested',
  'notification-svc.notification.contract_offer_received_requested',
  'notification-svc.notification.contract_signature_recorded_requested',
  'notification-svc.notification.contract_activated_requested',
  'notification-svc.notification.mutual_replacement_proposed_requested',
  'notification-svc.category.approved',
  'notification-svc.category.rejected',
  // product-service's plot evidence command (D104), on the same exchange.
  'notification-svc.notification.plot_evidence_requested',
  // and its listing moderation command (D158).
  'notification-svc.notification.listing_moderation_requested',
  'notification-svc.notification.user_kyc_result_requested',
  'notification-svc.notification.user_lock_changed_requested',
  // user-service's organisation notices and invitations (D132), same row.
  'notification-svc.notification.organization_authority_notice_requested',
  'notification-svc.notification.organization_invitation_requested',
  // user-service's staff, licence and recovery notices (D141), same row.
  'notification-svc.notification.staff_account_changed_requested',
  'notification-svc.notification.inspector_licence_reminder_requested',
  'notification-svc.notification.account_recovery_notice_requested',
  // and the result of a papers recovery (D184).
  'notification-svc.notification.account_recovery_result_requested',
  'notification-svc.notification.level1_5_assignment_waiting_requested',
  'notification-svc.notification.level1_5_inspector_assignment_requested',
  'notification-svc.notification.level2_commission_requested',
  'notification-svc.notification.milestone_anchor_requested',
  'notification-svc.notification.audit_digest_requested',
  'notification-svc.notification.audit_failure_requested',
  'notification-svc.notification.evidence_document_request_requested',
  'notification-svc.notification.security_lock_changed_requested',
  'notification-svc.notification.reconciliation_mismatch_requested',
  'notification-svc.notification.verifier_key_anchor_requested',
  'notification-svc.notification.escrow_leg_alert_requested',
  'notification-svc.notification.escrow_remedy_leg_alert_requested',
  'notification-svc.notification.escrow_remedy_rejected_requested',
];

/** The exchange row a queue belongs to, from the routing key in its name. */
const dlxOf = (queue: string): string => {
  const key = queue.replace('notification-svc.', '').replace(/\.dlq$/, '');
  if (
    key.startsWith('category.') ||
    key === 'notification.plot_evidence_requested' ||
    key === 'notification.listing_moderation_requested'
  ) {
    return 'notification-svc.events.dlx';
  }
  if (
    key.startsWith('notification.user_') ||
    key.startsWith('notification.organization_') ||
    key === 'user.staff_account_changed' ||
    key === 'notification.staff_account_changed_requested' ||
    key === 'notification.inspector_licence_reminder_requested' ||
    key.startsWith('notification.account_recovery_')
  ) {
    return 'notification-svc.user.dlx';
  }
  if (
    key.startsWith('notification.level1_5_') ||
    key === 'notification.level2_commission_requested'
  ) {
    return 'notification-svc.inspection.dlx';
  }
  if (
    key === 'notification.milestone_anchor_requested' ||
    key === 'notification.evidence_document_request_requested' ||
    key.startsWith('notification.audit_')
  ) {
    return 'notification-svc.audit.dlx';
  }
  if (
    key === 'notification.security_lock_changed_requested' ||
    key === 'notification.reconciliation_mismatch_requested' ||
    key === 'notification.verifier_key_anchor_requested'
  ) {
    return 'notification-svc.bank.dlx';
  }
  if (key.startsWith('notification.escrow_')) {
    return 'notification-svc.escrow.dlx';
  }
  return 'notification-svc.contracts.dlx';
};

describe('topology (must match the Java RabbitMQConfig)', () => {
  // Not a mail: a locked OPERATOR loses their replay proposals (#1087).
  const ALL_QUEUES = [
    ...EXPECTED_QUEUES,
    'notification-svc.user.staff_account_changed',
  ];

  it('names the 39 mail queues, the staff account queue and their DLQs', () => {
    expect(queueNames()).toEqual(EXPECTED_QUEUES);
    expect(consumedQueues()).toEqual(ALL_QUEUES);
    expect(dlqNames()).toEqual(ALL_QUEUES.map((q) => `${q}.dlq`));
  });

  it('declares exactly 14 durable, non auto-delete exchanges', async () => {
    const { channel, exchanges } = recordingChannel();
    await declareTopology(channel);

    const durable = { durable: true, autoDelete: false };
    expect(exchanges).toEqual([
      ['agricontract.contracts', 'topic', durable],
      ['notification-svc.contracts.dlx', 'direct', durable],
      ['agricontract.events', 'topic', durable],
      ['notification-svc.events.dlx', 'direct', durable],
      // user-service declares agricontract.user with the same options
      // (RabbitConfiguration.userExchange: durable, not auto-delete).
      ['agricontract.user', 'topic', durable],
      ['notification-svc.user.dlx', 'direct', durable],
      // inspection-service's outbox exchange (#439), same options.
      ['agricontract.inspection', 'topic', durable],
      ['notification-svc.inspection.dlx', 'direct', durable],
      // audit-service's outbox exchange, by the same convention (no outbox yet).
      ['agricontract.audit', 'topic', durable],
      ['notification-svc.audit.dlx', 'direct', durable],
      // bank-service's outbox exchange (agricontract.eventing.outbox.exchange).
      ['agricontract.bank', 'topic', durable],
      ['notification-svc.bank.dlx', 'direct', durable],
      // escrow-service declares agricontract.escrow with the same options
      // (RabbitMQConfig: TopicExchange("agricontract.escrow", true, false)).
      ['agricontract.escrow', 'topic', durable],
      ['notification-svc.escrow.dlx', 'direct', durable],
    ]);
  });

  it('declares 80 queues: main queues with only x-dead-letter-exchange, DLQs without arguments', async () => {
    const { channel, queues } = recordingChannel();
    await declareTopology(channel);

    expect(queues).toHaveLength(80);

    for (const q of ALL_QUEUES) {
      // toEqual on the whole options object also fails on any extra option
      // (exclusive, autoDelete, messageTtl, deadLetterRoutingKey, maxLength...).
      expect(queues).toContainEqual([
        q,
        { durable: true, arguments: { 'x-dead-letter-exchange': dlxOf(q) } },
      ]);
      expect(queues).toContainEqual([`${q}.dlq`, { durable: true }]);
    }

    for (const [name, options] of queues as Array<
      [string, Record<string, unknown>]
    >) {
      if (name.endsWith('.dlq')) {
        expect(options).toEqual({ durable: true });
        expect(options).not.toHaveProperty('arguments');
      } else {
        expect(Object.keys(options.arguments as object)).toEqual([
          'x-dead-letter-exchange',
        ]);
      }
    }
  });

  it('binds each queue to its exchange and each DLQ to its DLX with the same routing key and the queue name', async () => {
    const { channel, bindings } = recordingChannel();
    await declareTopology(channel);

    expect(bindings).toHaveLength(40 * 3);
    // A replayed message arrives with its queue name as routing key (§8b.1).
    for (const q of ALL_QUEUES) {
      expect(bindings).toContainEqual([`${q}.dlq`, dlxOf(q), q]);
    }
    expect(bindings).toContainEqual([
      STAFF_ACCOUNT_QUEUE,
      'agricontract.user',
      'user.staff_account_changed',
    ]);
    // contract-service's mutual termination proposal (D105), on its exchange.
    expect(bindings).toContainEqual([
      'notification-svc.notification.mutual_termination_proposed_requested',
      'agricontract.contracts',
      'notification.mutual_termination_proposed_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.mutual_termination_proposed_requested.dlq',
      'notification-svc.contracts.dlx',
      'notification.mutual_termination_proposed_requested',
    ]);
    // The replacement proposal (D128) shares that row; audit-service's
    // evidence document request (D135) rides its own exchange.
    expect(bindings).toContainEqual([
      'notification-svc.notification.mutual_replacement_proposed_requested.dlq',
      'notification-svc.contracts.dlx',
      'notification.mutual_replacement_proposed_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.evidence_document_request_requested',
      'agricontract.audit',
      'notification.evidence_document_request_requested',
    ]);
    // product-service's plot evidence command (D104) rides its outbox
    // exchange, with the DLX of the category events.
    expect(bindings).toContainEqual([
      'notification-svc.notification.plot_evidence_requested',
      'agricontract.events',
      'notification.plot_evidence_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.plot_evidence_requested.dlq',
      'notification-svc.events.dlx',
      'notification.plot_evidence_requested',
    ]);
    // So does its listing moderation command (D158).
    expect(bindings).toContainEqual([
      'notification-svc.notification.listing_moderation_requested',
      'agricontract.events',
      'notification.listing_moderation_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.listing_moderation_requested.dlq',
      'notification-svc.events.dlx',
      'notification.listing_moderation_requested',
    ]);
    // audit-service's settlement anchor (hash-chain §4.3), on its own exchange.
    expect(bindings).toContainEqual([
      'notification-svc.notification.milestone_anchor_requested',
      'agricontract.audit',
      'notification.milestone_anchor_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.milestone_anchor_requested.dlq',
      'notification-svc.audit.dlx',
      'notification.milestone_anchor_requested',
    ]);
    // #278: audit-service's digest and failure alert share the anchor's row,
    // bank-service's three commands have a row of their own.
    for (const [key, exchange, dlx] of [
      [
        'notification.audit_digest_requested',
        'agricontract.audit',
        'notification-svc.audit.dlx',
      ],
      [
        'notification.audit_failure_requested',
        'agricontract.audit',
        'notification-svc.audit.dlx',
      ],
      [
        'notification.security_lock_changed_requested',
        'agricontract.bank',
        'notification-svc.bank.dlx',
      ],
      [
        'notification.reconciliation_mismatch_requested',
        'agricontract.bank',
        'notification-svc.bank.dlx',
      ],
      [
        'notification.verifier_key_anchor_requested',
        'agricontract.bank',
        'notification-svc.bank.dlx',
      ],
    ]) {
      expect(bindings).toContainEqual([
        `notification-svc.${key}`,
        exchange,
        key,
      ]);
      expect(bindings).toContainEqual([
        `notification-svc.${key}.dlq`,
        dlx,
        key,
      ]);
    }
    // D96: contract-service declares these three ahead with the same names.
    for (const key of [
      'notification.milestone_status_requested',
      'notification.breach_notice_requested',
      'notification.remedy_finalized_requested',
    ]) {
      expect(bindings).toContainEqual([
        `notification-svc.${key}`,
        'agricontract.contracts',
        key,
      ]);
      expect(bindings).toContainEqual([
        `notification-svc.${key}.dlq`,
        'notification-svc.contracts.dlx',
        key,
      ]);
    }
    expect(bindings).toContainEqual([
      'notification-svc.notification.contract_document_ready_requested',
      'agricontract.contracts',
      'notification.contract_document_ready_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.contract_document_ready_requested.dlq',
      'notification-svc.contracts.dlx',
      'notification.contract_document_ready_requested',
    ]);
    // contract-service's funding status (milestone-escrow §6b), on its exchange.
    expect(bindings).toContainEqual([
      'notification-svc.notification.milestone_funding_status_requested',
      'agricontract.contracts',
      'notification.milestone_funding_status_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.milestone_funding_status_requested.dlq',
      'notification-svc.contracts.dlx',
      'notification.milestone_funding_status_requested',
    ]);
    // escrow-service's remedy alerts (D93): same exchange, same DLX.
    for (const key of [
      'notification.escrow_remedy_leg_alert_requested',
      'notification.escrow_remedy_rejected_requested',
    ]) {
      expect(bindings).toContainEqual([
        `notification-svc.${key}`,
        'agricontract.escrow',
        key,
      ]);
      expect(bindings).toContainEqual([
        `notification-svc.${key}.dlq`,
        'notification-svc.escrow.dlx',
        key,
      ]);
    }
    // escrow-service's leg monitor (D68) publishes to its own exchange.
    expect(bindings).toContainEqual([
      'notification-svc.notification.escrow_leg_alert_requested',
      'agricontract.escrow',
      'notification.escrow_leg_alert_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.escrow_leg_alert_requested.dlq',
      'notification-svc.escrow.dlx',
      'notification.escrow_leg_alert_requested',
    ]);
    // The names inspection-service is to declare ahead of us (#439, D57).
    expect(bindings).toContainEqual([
      'notification-svc.notification.level1_5_inspector_assignment_requested',
      'agricontract.inspection',
      'notification.level1_5_inspector_assignment_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.level1_5_inspector_assignment_requested.dlq',
      'notification-svc.inspection.dlx',
      'notification.level1_5_inspector_assignment_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.level1_5_assignment_waiting_requested',
      'agricontract.inspection',
      'notification.level1_5_assignment_waiting_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.level1_5_assignment_waiting_requested.dlq',
      'notification-svc.inspection.dlx',
      'notification.level1_5_assignment_waiting_requested',
    ]);
    // inspection-service's Level 2 commission (D114/D115), same row and DLX.
    expect(bindings).toContainEqual([
      'notification-svc.notification.level2_commission_requested',
      'agricontract.inspection',
      'notification.level2_commission_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.level2_commission_requested.dlq',
      'notification-svc.inspection.dlx',
      'notification.level2_commission_requested',
    ]);
    // user-service publishes the KYC command to its own exchange and declares
    // nothing for us, so this binding is the only route it has.
    expect(bindings).toContainEqual([
      'notification-svc.notification.user_kyc_result_requested',
      'agricontract.user',
      'notification.user_kyc_result_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.user_kyc_result_requested.dlq',
      'notification-svc.user.dlx',
      'notification.user_kyc_result_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.user_lock_changed_requested',
      'agricontract.user',
      'notification.user_lock_changed_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.user_lock_changed_requested.dlq',
      'notification-svc.user.dlx',
      'notification.user_lock_changed_requested',
    ]);
    // The other user-service commands (D132, D141, D184), on the same row.
    for (const key of [
      'notification.organization_authority_notice_requested',
      'notification.organization_invitation_requested',
      'notification.staff_account_changed_requested',
      'notification.inspector_licence_reminder_requested',
      'notification.account_recovery_notice_requested',
      'notification.account_recovery_result_requested',
    ]) {
      expect(bindings).toContainEqual([
        `notification-svc.${key}`,
        'agricontract.user',
        key,
      ]);
      expect(bindings).toContainEqual([
        `notification-svc.${key}.dlq`,
        'notification-svc.user.dlx',
        key,
      ]);
    }
    // Exactly the queue, DLX and binding contract-service declares ahead of us
    // (ConsumerQueuesDeclaredAhead), so its declaration and ours are the same.
    expect(bindings).toContainEqual([
      'notification-svc.notification.contract_anchor_requested',
      'agricontract.contracts',
      'notification.contract_anchor_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.contract_anchor_requested.dlq',
      'notification-svc.contracts.dlx',
      'notification.contract_anchor_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.activation_cancel_requested',
      'agricontract.contracts',
      'notification.activation_cancel_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.activation_cancel_requested.dlq',
      'notification-svc.contracts.dlx',
      'notification.activation_cancel_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.contract_terminated_requested',
      'agricontract.contracts',
      'notification.contract_terminated_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.contract_terminated_requested.dlq',
      'notification-svc.contracts.dlx',
      'notification.contract_terminated_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.contract_activation_failed_requested',
      'agricontract.contracts',
      'notification.contract_activation_failed_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.notification.contract_activation_failed_requested.dlq',
      'notification-svc.contracts.dlx',
      'notification.contract_activation_failed_requested',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.category.rejected',
      'agricontract.events',
      'category.rejected',
    ]);
    expect(bindings).toContainEqual([
      'notification-svc.category.rejected.dlq',
      'notification-svc.events.dlx',
      'category.rejected',
    ]);
    for (const [queue, , key] of bindings as string[][]) {
      expect([key, `notification-svc.${key}`]).toContain(
        queue.replace(/\.dlq$/, ''),
      );
    }
  });

  /*
   * #398 (contract events) and #421 (escrow events): neither is consumed any
   * more, and nothing publishes them. A broker that already has their queues
   * keeps them bound and filling until they are deleted, so every start deletes
   * them, after the current topology.
   */
  describe('retired Phase 1 queues', () => {
    const RETIRED = [
      ...['signed', 'delivered', 'cancelled', 'disputed'].map(
        (event) => `notification-svc.contract.${event}`,
      ),
      ...['locked', 'released', 'penalized'].map(
        (event) => `notification-svc.escrow.${event}`,
      ),
    ].flatMap((queue) => [queue, `${queue}.dlq`]);

    it('are exactly the four contract and three escrow queues, with their DLQs', () => {
      expect([...RETIRED_QUEUES].sort()).toEqual([...RETIRED].sort());
    });

    it('are deleted on every declaration, after the current queues are declared', async () => {
      const order: string[] = [];
      const { channel, deleted } = recordingChannel();
      const traced = {
        ...channel,
        assertQueue: (...args: Parameters<TopologyChannel['assertQueue']>) => {
          order.push('assert');
          return channel.assertQueue(...args);
        },
        deleteQueue: (...args: Parameters<TopologyChannel['deleteQueue']>) => {
          order.push('delete');
          return channel.deleteQueue(...args);
        },
      };

      await declareTopology(traced);
      await declareTopology(traced);

      expect(deleted).toEqual([...RETIRED_QUEUES, ...RETIRED_QUEUES]);
      // Each declaration asserts every queue and its DLQ, then deletes.
      const asserted = consumedQueues().length * 2;
      const retired = asserted + RETIRED_QUEUES.length;
      expect(order.slice(0, asserted).every((step) => step === 'assert')).toBe(
        true,
      );
      expect(
        order.slice(asserted, retired).every((step) => step === 'delete'),
      ).toBe(true);
    });

    it('are never declared, bound, consumed or watched', async () => {
      const { channel, queues, bindings } = recordingChannel();
      await declareTopology(channel);

      const touched = [
        ...queues.map(([q]) => q),
        ...bindings.map(([q]) => q),
        ...consumedQueues(),
        ...dlqNames(),
      ];
      for (const queue of RETIRED) expect(touched).not.toContain(queue);
    });

    it('reports a deleted queue that still held messages, and only that one', async () => {
      const { channel } = recordingChannel();
      const warn = jest.fn();
      const counting = {
        ...channel,
        deleteQueue: (queue: string) =>
          Promise.resolve({
            messageCount:
              queue === 'notification-svc.contract.signed.dlq' ? 3 : 0,
          }),
      };

      await declareTopology(counting, { warn });

      expect(warn.mock.calls).toEqual([
        [
          'Deleted retired queue notification-svc.contract.signed.dlq with 3 message(s) (#398, #421)',
        ],
      ]);
    });
  });
});
