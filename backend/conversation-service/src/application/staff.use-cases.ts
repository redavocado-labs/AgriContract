import { STAFF_ROLES, requireRole, type Actor } from './access';
import { checkRange } from './conversation.use-cases';
import {
  ConversationNotFoundError,
  StateConflictError,
  ValidationError,
} from './errors';
import type {
  Clock,
  ConversationStore,
  DisputeStatusPort,
  MessageRange,
} from './ports';
import {
  conversationView,
  messageView,
  type ConversationView,
  type MessageView,
} from './views';

/** readConversationForDispute `reason`: 10 to 500 characters. */
export const REASON_MIN_LENGTH = 10;
export const REASON_MAX_LENGTH = 500;

/**
 * OPERATOR and ARBITRATOR (design §2.4): no reading of chats day to day. They
 * find a conversation by contract (metadata only), and read its messages only
 * while a linked contract has an open dispute, with a reason, each read
 * recorded before anything is returned.
 */
export class StaffUseCases {
  constructor(
    private readonly store: ConversationStore,
    private readonly disputes: DisputeStatusPort,
    private readonly clock: Clock,
  ) {}

  /** listConversationsForStaff: no message text, so no dispute check and no read-audit. */
  async conversationsOfContract(
    actor: Actor,
    contractId: string,
  ): Promise<ConversationView[]> {
    requireRole(actor, STAFF_ROLES);
    return this.store.read(async (tx) => {
      const views: ConversationView[] = [];
      for (const conversation of await tx.conversationsOfContract(contractId)) {
        const contracts = await tx.contractsOf(conversation.conversationId);
        views.push(
          conversationView(conversation, {
            contractIds: contracts.map((c) => c.contractId),
            unread: 0,
            rfqUpdatedSinceLastRead: false,
          }),
        );
      }
      return views;
    });
  }

  /**
   * readConversationForDispute: asks contract-service right before the read
   * (fail-closed: no answer, no read), so a dispute that just closed blocks
   * the read at once.
   */
  async readForDispute(
    actor: Actor,
    conversationId: string,
    reason: string,
    range: MessageRange,
  ): Promise<MessageView[]> {
    requireRole(actor, STAFF_ROLES);
    checkRange(range);
    const trimmed = reason.trim();
    if (
      [...trimmed].length < REASON_MIN_LENGTH ||
      [...trimmed].length > REASON_MAX_LENGTH
    ) {
      throw new ValidationError([
        `reason must be ${REASON_MIN_LENGTH} to ${REASON_MAX_LENGTH} characters`,
      ]);
    }

    const contracts = await this.store.read(async (tx) => {
      if ((await tx.findConversation(conversationId)) === null) {
        throw new ConversationNotFoundError(conversationId);
      }
      return tx.contractsOf(conversationId);
    });
    const open: string[] = [];
    for (const contract of contracts) {
      if (await this.disputes.isOpen(contract.contractId)) {
        open.push(contract.contractId);
      }
    }
    if (open.length === 0) {
      throw new StateConflictError(
        'NO_OPEN_DISPUTE',
        'No contract of this conversation has an open dispute',
      );
    }

    return this.store.inTransaction(async (tx) => {
      await tx.insertStaffReadAudit({
        conversationId,
        staffUserId: actor.userId,
        staffRoles: actor.roles.filter((role) =>
          (STAFF_ROLES as readonly string[]).includes(role),
        ),
        reason: trimmed,
        openDisputeContractIds: open,
        range,
        readAt: this.clock.now(),
      });
      return (await tx.messages(conversationId, range)).map(messageView);
    });
  }
}
