import { STAFF_ACCOUNT_CHANGED, USER_EXCHANGE } from '@agricontract/eventing';
import type { Channel } from 'amqplib';

/*
 * RabbitMQ topology of notification-service, identical to the Java
 * RabbitMQConfig. These queues already exist on the broker: any option that
 * differs (durability, arguments, ...) makes RabbitMQ answer
 * PRECONDITION_FAILED and close the channel, so keep every option explicit.
 */

/** One row = one source exchange, its dead-letter exchange and routing keys. Phase 2 adds rows. */
export const TOPOLOGY = [
  {
    exchange: 'agricontract.contracts',
    dlx: 'notification-svc.contracts.dlx',
    routingKeys: [
      'notification.contract_anchor_requested',
      'notification.activation_cancel_requested',
      'notification.contract_activation_failed_requested',
      'notification.contract_terminated_requested',
      'notification.milestone_funding_status_requested',
      'notification.contract_document_ready_requested',
      'notification.milestone_status_requested',
      'notification.breach_notice_requested',
      'notification.remedy_finalized_requested',
      'notification.mutual_termination_proposed_requested',
      'notification.contract_offer_received_requested',
      'notification.contract_signature_recorded_requested',
      'notification.contract_activated_requested',
      'notification.mutual_replacement_proposed_requested',
    ],
  },
  {
    // product-service's outbox exchange (OutboxPoller publishes every row
    // here, routed by its event type): the Phase 1 category events, the
    // plot evidence and the listing moderation commands share it, and its DLX.
    exchange: 'agricontract.events',
    dlx: 'notification-svc.events.dlx',
    routingKeys: [
      'category.approved',
      'category.rejected',
      'notification.plot_evidence_requested',
      'notification.listing_moderation_requested',
    ],
  },
  {
    // user-service's outbox exchange (agricontract.eventing.outbox.exchange).
    exchange: 'agricontract.user',
    dlx: 'notification-svc.user.dlx',
    routingKeys: [
      'notification.user_kyc_result_requested',
      'notification.user_lock_changed_requested',
      'notification.organization_authority_notice_requested',
      'notification.organization_invitation_requested',
      'notification.staff_account_changed_requested',
      'notification.inspector_licence_reminder_requested',
      'notification.account_recovery_notice_requested',
      'notification.account_recovery_result_requested',
    ],
  },
  {
    // inspection-service's outbox exchange, by the agricontract.<service>
    // convention of the other publishers: inspection-service has no outbox
    // yet (#439), so it must publish here for this binding to route.
    exchange: 'agricontract.inspection',
    dlx: 'notification-svc.inspection.dlx',
    routingKeys: [
      'notification.level1_5_assignment_waiting_requested',
      'notification.level1_5_inspector_assignment_requested',
      'notification.level2_commission_requested',
    ],
  },
  {
    // audit-service's outbox exchange, by the agricontract.<service>
    // convention of the other publishers: audit-service has no outbox yet
    // (outbox disabled), so it must publish here for this binding to route.
    exchange: 'agricontract.audit',
    dlx: 'notification-svc.audit.dlx',
    routingKeys: [
      'notification.milestone_anchor_requested',
      'notification.audit_digest_requested',
      'notification.audit_failure_requested',
      'notification.evidence_document_request_requested',
    ],
  },
  {
    // bank-service's outbox exchange (agricontract.eventing.outbox.exchange).
    exchange: 'agricontract.bank',
    dlx: 'notification-svc.bank.dlx',
    routingKeys: [
      'notification.security_lock_changed_requested',
      'notification.reconciliation_mismatch_requested',
      'notification.verifier_key_anchor_requested',
    ],
  },
  {
    // escrow-service's outbox exchange (agricontract.eventing.outbox.exchange).
    exchange: 'agricontract.escrow',
    dlx: 'notification-svc.escrow.dlx',
    routingKeys: [
      'notification.escrow_leg_alert_requested',
      'notification.escrow_remedy_leg_alert_requested',
      'notification.escrow_remedy_rejected_requested',
    ],
  },
] as const;

export type RoutingKey = (typeof TOPOLOGY)[number]['routingKeys'][number];

/**
 * Phase 2 notification commands: a full event envelope whose
 * `payload.recipients` carries the addresses (notification-commands.yaml),
 * not a flat Phase 1 event. They ride their publisher's exchange and are
 * routed by their eventType (design §2.1), so the commands of
 * agricontract.contracts share one TOPOLOGY row and one DLX.
 *
 * `notification.contract_anchor_requested` is the signed-contract email.
 * contract-service already writes it to its outbox (#360) and declares this
 * queue, its DLQ and the DLX ahead of us (ConsumerQueuesDeclaredAhead), so
 * the names and options here must stay byte-identical to that class.
 *
 * `notification.activation_cancel_requested` (D42) tells the other party a
 * cancel was requested on a contract whose deposit lock failed. Declared ahead
 * the same way (CANCEL_REQUESTED_QUEUE), same DLX.
 *
 * `notification.contract_activation_failed_requested` (D42) tells both
 * parties the deposits of a signed contract could not be locked. Declared
 * ahead the same way (ACTIVATION_FAILED_QUEUE), same DLX.
 *
 * `notification.contract_terminated_requested` (D43) tells the parties how a
 * contract or an offer ended, one template per termination type. Declared
 * ahead the same way (TERMINATED_REQUESTED_QUEUE), same DLX.
 *
 * `notification.milestone_funding_status_requested` (milestone-escrow §6b)
 * tells the recipients it names about the buyer's funding of a milestone:
 * reminder, failed lock, end of the cure window. Same exchange, same DLX.
 *
 * `notification.contract_document_ready_requested` (design §3.3) mails both
 * parties the final signed contract PDF, read from file-service. Same
 * exchange, same DLX, and likewise not yet published nor declared ahead.
 *
 * `notification.milestone_status_requested`, `notification.breach_notice_requested`
 * and `notification.remedy_finalized_requested` (D96) tell the parties how a
 * milestone moves, that a breach case opened, and every finalized remedy
 * decision. Same exchange, same DLX; contract-service declares all three ahead
 * (ConsumerQueuesDeclaredAhead, D96) with these exact names and options.
 *
 * `notification.milestone_anchor_requested` (hash-chain design §4.3) mails
 * both parties the settlement of a milestone with the OpenTimestamps proof
 * of its audit record attached (design §3.3). It rides audit-service's
 * exchange, agricontract.audit, in a row of its own with the DLX
 * notification-svc.audit.dlx. audit-service publishes nothing yet; it must
 * publish on this exchange, and if it declares the queue ahead, copy these
 * names and options byte for byte.
 *
 * `notification.audit_digest_requested` and
 * `notification.audit_failure_requested` (hash-chain design §5.1, §5.2) are
 * the weekly digest to the Software Buyer contacts and the integrity alert to
 * the Admin and those contacts at once. Same exchange, same row, same DLX as
 * the settlement anchor, and the same rule if audit-service declares them.
 *
 * `notification.security_lock_changed_requested`,
 * `notification.reconciliation_mismatch_requested` and
 * `notification.verifier_key_anchor_requested` (bank design §3.5.4, §5b.1,
 * §3.5.6) are the kill-switch email, the ledger/audit mismatch alert and the
 * External Verifier's key fingerprint. They ride bank-service's outbox
 * exchange, agricontract.bank, in a row of their own with the DLX
 * notification-svc.bank.dlx. bank-service publishes none of them yet and
 * declares no queue ahead; should it, it must copy these names and options
 * byte for byte.
 *
 * `notification.user_kyc_result_requested` tells a user the KYC decision on
 * their organisation; its one address is `payload.recipientEmail`. It rides
 * user-service's exchange, agricontract.user, in a row of its own. Unlike
 * contract-service, user-service declares no queue ahead of us, so this
 * declaration is the only one: until notification-service has started once,
 * user-service's publish is returned unroutable, and its outbox poller stops
 * at that row and retries it on every poll, holding back the rows after it.
 *
 * `notification.user_lock_changed_requested` tells a user their reputation
 * lock changed, once user-service has applied it; same exchange, same row,
 * same DLX, and likewise declared by no one else.
 *
 * `notification.organization_authority_notice_requested` and
 * `notification.organization_invitation_requested` (D132, user-service design
 * §10.4-§10.6) tell one person about an authority in their organisation, or
 * invite them to join it; the person may have no account. Same exchange, same
 * row, same DLX as the other user-service commands, and likewise declared by
 * no one else.
 *
 * `notification.staff_account_changed_requested`,
 * `notification.inspector_licence_reminder_requested` and
 * `notification.account_recovery_notice_requested` (D141, user-service
 * design §13-§14) tell the other ADMINs about a staff account change, the
 * INSPECTOR and OPERATORs about an expiring licence, and the old email and
 * organisation members about an account recovery. Same exchange, same row,
 * same DLX, likewise declared by no one else.
 *
 * `notification.account_recovery_result_requested` (D184) tells whoever asked
 * for an account back with identity papers how it ended. Same exchange, same
 * row, same DLX, likewise declared by no one else.
 *
 * `notification.level1_5_assignment_waiting_requested` (D49) tells the
 * Operator a Level 1.5 inspection request is waiting for an inspector, and
 * when it got one. It rides inspection-service's exchange,
 * agricontract.inspection, in a row of its own with its own DLX.
 * inspection-service is to declare this queue ahead as well (#439), so the
 * names and options here are the ones it must copy byte for byte.
 *
 * `notification.level1_5_inspector_assignment_requested` (D57) tells the
 * assigned inspector about a Level 1.5 case and, if the dispute ends first,
 * that it was cancelled. Same exchange, same row, same DLX; inspection-service
 * declares this queue ahead too, with these exact names and options.
 *
 * `notification.level2_commission_requested` (D114/D115) mails the Level 2
 * request to the organisation the signed contract names and a neutral notice
 * to the buyer and the seller. Same exchange, same row, same DLX; should
 * inspection-service declare it ahead, it must copy these names and options
 * byte for byte.
 *
 * `notification.escrow_leg_alert_requested` (D68) tells the Operator a
 * deposit leg has waited on the bank too long, got its result after all, or
 * ran out of return resends (milestone-escrow design §3.1b). It rides
 * escrow-service's exchange, agricontract.escrow, in a row of its own with
 * the DLX notification-svc.escrow.dlx. Should escrow-service declare this
 * queue ahead (#528), it must copy these names and options byte for byte.
 *
 * `notification.escrow_remedy_leg_alert_requested` (D93) tells the Operator a
 * money leg of a finalized remedy decision was refused by the bank with no
 * resend left, and `notification.escrow_remedy_rejected_requested` (D93) that
 * escrow refused a whole remedy decision (milestone-escrow design §6.8). Same
 * exchange, same row, same DLX as the leg alert; should escrow-service declare
 * them ahead (#609), the same byte-for-byte rule holds.
 *
 * `notification.mutual_termination_proposed_requested` (D105,
 * milestone-escrow §6.5) tells the other party one party proposed to end the
 * contract by mutual agreement, and until when they can confirm. Same
 * exchange, same row, same DLX as the other contract-service commands; should
 * contract-service declare it ahead (ConsumerQueuesDeclaredAhead, D96), it
 * must copy these names and options byte for byte.
 *
 * `notification.plot_evidence_requested` (D104, UC12 MSG26) asks a seller for
 * more evidence on a plot; its one address is `payload.recipientEmail`. It
 * rides product-service's exchange, agricontract.events, where its outbox
 * poller publishes every row by event type, in the row of the Phase 1
 * category events and with their DLX notification-svc.events.dlx. Should
 * product-service declare this queue ahead (#142), it must copy these names
 * and options byte for byte.
 *
 * The three D147 commands of contract-service (design §4, §11):
 * `contract_offer_received_requested`, `contract_signature_recorded_requested`
 * and `contract_activated_requested`. Same exchange, row and DLX as the other
 * contract-service commands; contract-service declares them ahead (#909) with
 * these names and options byte for byte.
 *
 * `notification.listing_moderation_requested` (D158) tells a seller that an
 * OPERATOR suspended or unsuspended a listing; same exchange, row and DLX as
 * the plot evidence command, and the same rule should product-service declare
 * it ahead.
 *
 * `notification.mutual_replacement_proposed_requested` (D128) rides
 * contract-service's row and `notification.evidence_document_request_requested`
 * (D135) audit-service's; neither is published yet (#826, #845). The same
 * byte-for-byte rule holds should a publisher declare its queue ahead.
 */
export const COMMAND_ROUTING_KEYS = [
  'notification.contract_anchor_requested',
  'notification.activation_cancel_requested',
  'notification.contract_activation_failed_requested',
  'notification.contract_terminated_requested',
  'notification.milestone_funding_status_requested',
  'notification.contract_document_ready_requested',
  'notification.milestone_status_requested',
  'notification.breach_notice_requested',
  'notification.remedy_finalized_requested',
  'notification.milestone_anchor_requested',
  'notification.audit_digest_requested',
  'notification.audit_failure_requested',
  'notification.security_lock_changed_requested',
  'notification.reconciliation_mismatch_requested',
  'notification.verifier_key_anchor_requested',
  'notification.user_kyc_result_requested',
  'notification.user_lock_changed_requested',
  'notification.organization_authority_notice_requested',
  'notification.organization_invitation_requested',
  'notification.staff_account_changed_requested',
  'notification.inspector_licence_reminder_requested',
  'notification.account_recovery_notice_requested',
  'notification.account_recovery_result_requested',
  'notification.level1_5_assignment_waiting_requested',
  'notification.level1_5_inspector_assignment_requested',
  'notification.level2_commission_requested',
  'notification.escrow_leg_alert_requested',
  'notification.escrow_remedy_leg_alert_requested',
  'notification.escrow_remedy_rejected_requested',
  'notification.mutual_termination_proposed_requested',
  'notification.plot_evidence_requested',
  'notification.contract_offer_received_requested',
  'notification.contract_signature_recorded_requested',
  'notification.contract_activated_requested',
  'notification.listing_moderation_requested',
  'notification.mutual_replacement_proposed_requested',
  'notification.evidence_document_request_requested',
] as const;

export type CommandRoutingKey = (typeof COMMAND_ROUTING_KEYS)[number];

/** The flat Phase 1 events (D5), everything TOPOLOGY holds that is not a command. */
export type LegacyRoutingKey = Exclude<RoutingKey, CommandRoutingKey>;

export const isCommandRoutingKey = (
  key: RoutingKey,
): key is CommandRoutingKey =>
  (COMMAND_ROUTING_KEYS as readonly string[]).includes(key);

/** Routing keys of the flat Phase 1 events, in TOPOLOGY order. */
export const legacyRoutingKeys = (): LegacyRoutingKey[] =>
  TOPOLOGY.flatMap((row) => [...row.routingKeys]).filter(
    (key): key is LegacyRoutingKey => !isCommandRoutingKey(key),
  );

export const queueName = (routingKey: RoutingKey): string =>
  `notification-svc.${routingKey}`;

const routingKeys = (): RoutingKey[] =>
  TOPOLOGY.flatMap((row) => [...row.routingKeys]);

export const queueNames = (): string[] => routingKeys().map(queueName);

/** user.staff_account_changed: no mail, a locked OPERATOR loses their replay proposals (DeadLetterIntake). */
export const STAFF_ACCOUNT_QUEUE = `notification-svc.${STAFF_ACCOUNT_CHANGED}`;

export const consumedQueues = (): string[] => [
  ...queueNames(),
  STAFF_ACCOUNT_QUEUE,
];

export const dlqNames = (): string[] =>
  consumedQueues().map((queue) => `${queue}.dlq`);

/**
 * Queues of the Phase 1 contract events this service no longer consumes
 * (#398), each with its DLQ. contract-service stopped publishing
 * contract.delivered, contract.cancelled and contract.disputed (V5), and
 * publishes contract.signed as a Phase 2 golden-flow event (D38) that the flat
 * Phase 1 parser rejected, so every signature dead-lettered one message here.
 * The signed-contract email comes from notification.contract_anchor_requested.
 *
 * Leaving TOPOLOGY does not remove a queue from a broker that already has it:
 * it stays bound and keeps filling with nobody consuming it. So
 * declareTopology deletes these on every start. Deleting a queue removes its
 * bindings, and RabbitMQ answers delete-ok for a queue that does not exist, so
 * it is a no-op once done. contract.signed still has other queues
 * (escrow-svc, audit-svc), so contract-service's mandatory publish still
 * routes.
 *
 * The escrow queues go the same way (#421): escrow-service moved to the Phase 2
 * events and publishes no escrow.locked, escrow.released or escrow.penalized at
 * all, so those three queues, their DLQs and the agricontract.escrow row only
 * kept dead parsers, use cases and templates alive. Deleting a queue unbinds
 * it; agricontract.escrow is escrow-service's own exchange and is left alone.
 * agricontract.escrow and notification-svc.escrow.dlx came back with the
 * escrow leg alert (D68), whose queue is a new one, not one of these.
 */
export const RETIRED_QUEUES = [
  'notification-svc.contract.signed',
  'notification-svc.contract.delivered',
  'notification-svc.contract.cancelled',
  'notification-svc.contract.disputed',
  'notification-svc.escrow.locked',
  'notification-svc.escrow.released',
  'notification-svc.escrow.penalized',
].flatMap((queue) => [queue, `${queue}.dlq`]);

export type TopologyChannel = Pick<
  Channel,
  'assertExchange' | 'assertQueue' | 'bindQueue' | 'deleteQueue'
>;

/** What declareTopology reports; a logger in production. */
export interface TopologyLog {
  warn(message: string): void;
}

/**
 * Declares exchanges, queues, DLQs and bindings exactly as the Java service
 * does, then deletes RETIRED_QUEUES.
 */
export async function declareTopology(
  channel: TopologyChannel,
  log?: TopologyLog,
): Promise<void> {
  await declareCurrent(channel);
  await retire(channel, log);
}

/**
 * Deletes each retired queue, its messages included: they are Phase 2
 * contract.signed events the flat parser could never read, or Phase 1 contract
 * and escrow events nobody publishes any more. Not `ifEmpty`: a non-empty queue would make
 * RabbitMQ close the channel, and the topology step would then fail on every
 * reconnect. The count dropped is logged instead.
 */
async function retire(
  channel: TopologyChannel,
  log: TopologyLog | undefined,
): Promise<void> {
  for (const queue of RETIRED_QUEUES) {
    const { messageCount } = await channel.deleteQueue(queue);
    if (messageCount > 0) {
      log?.warn(
        `Deleted retired queue ${queue} with ${messageCount} message(s) (#398, #421)`,
      );
    }
  }
}

async function declareCurrent(channel: TopologyChannel): Promise<void> {
  for (const row of TOPOLOGY) {
    await channel.assertExchange(row.exchange, 'topic', {
      durable: true,
      autoDelete: false,
    });
    await channel.assertExchange(row.dlx, 'direct', {
      durable: true,
      autoDelete: false,
    });

    for (const key of row.routingKeys) {
      await declareQueue(channel, queueName(key), row, key);
    }
  }
  const user = TOPOLOGY.find((row) => row.exchange === USER_EXCHANGE)!;
  await declareQueue(channel, STAFF_ACCOUNT_QUEUE, user, STAFF_ACCOUNT_CHANGED);
}

async function declareQueue(
  channel: TopologyChannel,
  queue: string,
  row: { exchange: string; dlx: string },
  key: string,
): Promise<void> {
  const dlq = `${queue}.dlq`;
  await channel.assertQueue(queue, {
    durable: true,
    arguments: { 'x-dead-letter-exchange': row.dlx },
  });
  await channel.assertQueue(dlq, { durable: true });
  await channel.bindQueue(queue, row.exchange, key);
  // The DLX keeps the routing key of the delivery: the original one, or the
  // queue's own name after a replay through the default exchange.
  await channel.bindQueue(dlq, row.dlx, key);
  await channel.bindQueue(dlq, row.dlx, queue);
}
