import type { Conversation } from '../../src/domain/conversation';
import type { Message } from '../../src/domain/message';
import { DependencyUnavailableError } from '../../src/application/errors';
import type {
  ChainHead,
  Clock,
  ContractLifecycle,
  ConversationFilter,
  ConversationStore,
  ConversationTx,
  DisputeStatusPort,
  IdGenerator,
  LinkedContract,
  ListingOwnerPort,
  Membership,
  MembershipPort,
  MessagePush,
  MessageRange,
  PushPort,
  RfqOwner,
  RfqReference,
  RfqSummary,
  RfqSummaryPort,
  StaffReadAudit,
  StoredMessage,
  UnanchoredConversation,
} from '../../src/application/ports';

interface State {
  conversations: Map<string, Conversation>;
  contracts: Map<string, LinkedContract>;
  /** parked_contract_event, in id order. */
  parked: Array<ContractLifecycle & { parkedAt: Date }>;
  messages: StoredMessage[];
  rfqs: Map<string, RfqReference>;
  markers: Map<string, number>;
  audits: StaffReadAudit[];
  /** anchored_sequence per conversation. */
  anchored: Map<string, number>;
  /** conversation.chain_head_recorded written to the outbox, in order. */
  chainHeads: ChainHead[];
}

const copy = <T>(value: T): T => structuredClone(value);

/**
 * In-memory ConversationStore with the MySQL store's rules: UNIQUE (rfqId,
 * seller) for RFQ conversations, insert-only messages, forward-only markers, and a transaction
 * that leaves nothing behind when the work throws.
 */
export class InMemoryConversationStore implements ConversationStore {
  state: State = {
    conversations: new Map(),
    contracts: new Map(),
    parked: [],
    messages: [],
    rfqs: new Map(),
    markers: new Map(),
    audits: [],
    anchored: new Map(),
    chainHeads: [],
  };
  /** Set to fail the next write with this error. */
  failNextWrite: Error | null = null;

  async inTransaction<T>(work: (tx: ConversationTx) => Promise<T>): Promise<T> {
    const before = copy(this.state);
    try {
      return await work(this.tx());
    } catch (err) {
      this.state = before;
      throw err;
    }
  }

  read<T>(work: (tx: ConversationTx) => Promise<T>): Promise<T> {
    return work(this.tx());
  }

  /** The transaction view the event consumer binds to its connection. */
  tx(): ConversationTx {
    return new InMemoryTx(this);
  }

  messagesOf(conversationId: string): StoredMessage[] {
    return this.state.messages
      .filter((m) => m.conversationId === conversationId)
      .sort((a, b) => a.sequence - b.sequence);
  }

  /** Test setup: the conversation as it is stored. */
  add(conversation: Conversation): Conversation {
    this.state.conversations.set(
      conversation.conversationId,
      copy(conversation),
    );
    return conversation;
  }

  checkWrite(): void {
    const failure = this.failNextWrite;
    if (failure) {
      this.failNextWrite = null;
      throw failure;
    }
  }
}

class InMemoryTx implements ConversationTx {
  constructor(private readonly store: InMemoryConversationStore) {}

  private get s(): State {
    return this.store.state;
  }

  private visibleTo(c: Conversation, organizationId: string): boolean {
    return (
      c.buyerOrganizationId === organizationId ||
      (c.sellerOrganizationId === organizationId && c.sellerVisible)
    );
  }

  findConversation(conversationId: string): Promise<Conversation | null> {
    const found = this.s.conversations.get(conversationId);
    return Promise.resolve(found ? copy(found) : null);
  }

  findByRfqAndSeller(
    rfqId: string,
    sellerOrganizationId: string,
  ): Promise<Conversation | null> {
    const found = [...this.s.conversations.values()].find(
      (c) =>
        c.kind === 'RFQ' &&
        c.rfqId === rfqId &&
        c.sellerOrganizationId === sellerOrganizationId,
    );
    return Promise.resolve(found ? copy(found) : null);
  }

  conversationsOfRfq(rfqId: string): Promise<Conversation[]> {
    return Promise.resolve(
      [...this.s.conversations.values()]
        .filter((c) => c.rfqId === rfqId)
        .map(copy),
    );
  }

  insertConversation(
    conversation: Conversation,
  ): Promise<'INSERTED' | 'DUPLICATE'> {
    this.store.checkWrite();
    if (
      conversation.kind === 'RFQ' &&
      [...this.s.conversations.values()].some(
        (c) =>
          c.kind === 'RFQ' &&
          c.rfqId === conversation.rfqId &&
          c.sellerOrganizationId === conversation.sellerOrganizationId,
      )
    ) {
      return Promise.resolve('DUPLICATE');
    }
    this.s.conversations.set(conversation.conversationId, copy(conversation));
    return Promise.resolve('INSERTED');
  }

  updateConversation(
    conversationId: string,
    patch: Partial<Conversation>,
  ): Promise<void> {
    this.store.checkWrite();
    const found = this.s.conversations.get(conversationId);
    if (!found) throw new Error(`no conversation ${conversationId}`);
    this.s.conversations.set(conversationId, { ...found, ...copy(patch) });
    return Promise.resolve();
  }

  findContract(contractId: string): Promise<LinkedContract | null> {
    const found = this.s.contracts.get(contractId);
    return Promise.resolve(found ? copy(found) : null);
  }

  parkContractEvent(event: ContractLifecycle, now: Date): Promise<void> {
    this.store.checkWrite();
    this.s.parked.push({ ...copy(event), parkedAt: now });
    return Promise.resolve();
  }

  takeParkedContractEvents(contractId: string): Promise<ContractLifecycle[]> {
    const taken = this.s.parked
      .filter((e) => e.contractId === contractId)
      .sort((a, b) => a.occurredAt.getTime() - b.occurredAt.getTime());
    this.s.parked = this.s.parked.filter((e) => e.contractId !== contractId);
    return Promise.resolve(taken);
  }

  purgeParkedContractEvents(before: Date): Promise<number> {
    const kept = this.s.parked.filter((e) => e.parkedAt >= before);
    const purged = this.s.parked.length - kept.length;
    this.s.parked = kept;
    return Promise.resolve(purged);
  }

  contractsOf(conversationId: string): Promise<LinkedContract[]> {
    return Promise.resolve(
      [...this.s.contracts.values()]
        .filter((c) => c.conversationId === conversationId)
        .map(copy),
    );
  }

  linkContract(contract: LinkedContract): Promise<void> {
    this.store.checkWrite();
    if (
      this.s.contracts.has(contract.contractId) ||
      [...this.s.contracts.values()].some(
        (c) => c.conversationId === contract.conversationId,
      )
    ) {
      throw new Error(`duplicate contract link ${contract.contractId}`);
    }
    this.s.contracts.set(contract.contractId, copy(contract));
    return Promise.resolve();
  }

  setContractStatus(
    contractId: string,
    status: LinkedContract['status'],
  ): Promise<void> {
    this.store.checkWrite();
    const found = this.s.contracts.get(contractId);
    if (!found) throw new Error(`no contract ${contractId}`);
    found.status = status;
    return Promise.resolve();
  }

  findMessage(
    conversationId: string,
    sequence: number,
  ): Promise<StoredMessage | null> {
    const found = this.s.messages.find(
      (m) => m.conversationId === conversationId && m.sequence === sequence,
    );
    return Promise.resolve(found ? copy(found) : null);
  }

  findMessageByIdempotencyKey(
    conversationId: string,
    senderUserId: string,
    idempotencyKey: string,
  ): Promise<StoredMessage | null> {
    const found = this.s.messages.find(
      (m) =>
        m.conversationId === conversationId &&
        m.senderUserId === senderUserId &&
        m.idempotencyKey === idempotencyKey,
    );
    return Promise.resolve(found ? copy(found) : null);
  }

  insertMessage(message: StoredMessage): Promise<void> {
    this.store.checkWrite();
    if (
      this.s.messages.some(
        (m) =>
          m.conversationId === message.conversationId &&
          m.sequence === message.sequence,
      )
    ) {
      throw new Error('duplicate sequence');
    }
    this.s.messages.push(copy(message));
    return Promise.resolve();
  }

  messages(conversationId: string, range: MessageRange): Promise<Message[]> {
    const all = this.store.messagesOf(conversationId);
    let picked: StoredMessage[];
    if (range.afterSequence !== null) {
      picked = all
        .filter((m) => m.sequence > range.afterSequence!)
        .slice(0, range.limit);
    } else {
      const before = range.beforeSequence;
      picked = all
        .filter((m) => before === null || m.sequence < before)
        .slice(-range.limit);
    }
    return Promise.resolve(picked.map(copy));
  }

  findRfq(rfqId: string): Promise<RfqReference | null> {
    const found = this.s.rfqs.get(rfqId);
    return Promise.resolve(found ? copy(found) : null);
  }

  rememberRfq(rfq: RfqReference): Promise<void> {
    this.store.checkWrite();
    const known = this.s.rfqs.get(rfq.rfqId);
    this.s.rfqs.set(rfq.rfqId, {
      rfqId: rfq.rfqId,
      buyerOrganizationId:
        known?.buyerOrganizationId ?? rfq.buyerOrganizationId,
      status: known?.status === 'CLOSED' ? 'CLOSED' : rfq.status,
      latestVersion: Math.max(known?.latestVersion ?? 0, rfq.latestVersion),
    });
    return Promise.resolve();
  }

  readMarker(conversationId: string, userId: string): Promise<number> {
    return Promise.resolve(
      this.s.markers.get(`${conversationId}|${userId}`) ?? 0,
    );
  }

  moveReadMarker(
    conversationId: string,
    userId: string,
    lastReadSequence: number,
  ): Promise<void> {
    this.store.checkWrite();
    const key = `${conversationId}|${userId}`;
    this.s.markers.set(
      key,
      Math.max(this.s.markers.get(key) ?? 0, lastReadSequence),
    );
    return Promise.resolve();
  }

  async unreadIn(conversationId: string, userId: string): Promise<number> {
    const marker = await this.readMarker(conversationId, userId);
    return this.store
      .messagesOf(conversationId)
      .filter((m) => m.sequence > marker && m.senderUserId !== userId).length;
  }

  async unreadTotal(organizationId: string, userId: string): Promise<number> {
    let total = 0;
    for (const c of this.s.conversations.values()) {
      if (this.visibleTo(c, organizationId)) {
        total += await this.unreadIn(c.conversationId, userId);
      }
    }
    return total;
  }

  async rfqUpdatedSinceRead(
    conversationId: string,
    userId: string,
  ): Promise<boolean> {
    const marker = await this.readMarker(conversationId, userId);
    return this.store
      .messagesOf(conversationId)
      .some((m) => m.sequence > marker && m.systemEvent === 'RFQ_UPDATED');
  }

  conversationsOf(
    organizationId: string,
    filter: ConversationFilter,
    page: number,
    size: number,
  ): Promise<{ content: Conversation[]; total: number }> {
    const matching = [...this.s.conversations.values()]
      .filter((c) => this.visibleTo(c, organizationId))
      .filter((c) => filter.rfqId === null || c.rfqId === filter.rfqId)
      .filter(
        (c) =>
          filter.contractId === null ||
          this.s.contracts.get(filter.contractId)?.conversationId ===
            c.conversationId,
      )
      .sort(
        (a, b) =>
          (b.lastMessageAt?.getTime() ?? b.createdAt.getTime()) -
          (a.lastMessageAt?.getTime() ?? a.createdAt.getTime()),
      );
    return Promise.resolve({
      content: matching.slice(page * size, (page + 1) * size).map(copy),
      total: matching.length,
    });
  }

  conversationsOfContract(contractId: string): Promise<Conversation[]> {
    const link = this.s.contracts.get(contractId);
    const found = link && this.s.conversations.get(link.conversationId);
    return Promise.resolve(found ? [copy(found)] : []);
  }

  insertStaffReadAudit(audit: StaffReadAudit): Promise<void> {
    this.store.checkWrite();
    this.s.audits.push(copy(audit));
    return Promise.resolve();
  }

  unanchored(limit: number): Promise<UnanchoredConversation[]> {
    const due: UnanchoredConversation[] = [];
    for (const link of this.s.contracts.values()) {
      const c = this.s.conversations.get(link.conversationId);
      if (
        c?.kind === 'CONTRACT' &&
        c.lastSequence > (this.s.anchored.get(c.conversationId) ?? 0)
      ) {
        due.push({
          conversationId: c.conversationId,
          contractId: link.contractId,
          lastSequence: c.lastSequence,
        });
      }
    }
    return Promise.resolve(due.slice(0, limit));
  }

  recordChainHead(head: ChainHead): Promise<void> {
    this.store.checkWrite();
    this.s.chainHeads.push(copy(head));
    this.s.anchored.set(
      head.conversationId,
      Math.max(
        this.s.anchored.get(head.conversationId) ?? 0,
        head.lastSequence,
      ),
    );
    return Promise.resolve();
  }
}

export class FakeMemberships implements MembershipPort {
  readonly members = new Map<string, Membership>();
  readonly calls: Array<{ userId: string; fresh: boolean }> = [];
  unavailable = false;

  add(membership: Membership): Membership {
    this.members.set(membership.userId, membership);
    return membership;
  }

  find(
    userId: string,
    options: { fresh: boolean },
  ): Promise<Membership | null> {
    this.calls.push({ userId, fresh: options.fresh });
    if (this.unavailable) {
      return Promise.reject(
        new DependencyUnavailableError('user-service', 'TIMEOUT'),
      );
    }
    return Promise.resolve(this.members.get(userId) ?? null);
  }
}

export class FakeDisputes implements DisputeStatusPort {
  readonly open = new Set<string>();
  readonly asked: string[] = [];
  unavailable = false;

  isOpen(contractId: string): Promise<boolean> {
    this.asked.push(contractId);
    if (this.unavailable) {
      return Promise.reject(
        new DependencyUnavailableError('contract-service', 'TIMEOUT'),
      );
    }
    return Promise.resolve(this.open.has(contractId));
  }
}

export class FakeRfqSummaries implements RfqSummaryPort {
  readonly summaries = new Map<string, RfqSummary>();
  readonly owners = new Map<string, RfqOwner>();
  unavailable = false;

  latest(rfqId: string): Promise<RfqSummary | null> {
    return Promise.resolve(this.summaries.get(rfqId) ?? null);
  }

  owner(rfqId: string): Promise<RfqOwner | null> {
    if (this.unavailable) {
      return Promise.reject(
        new DependencyUnavailableError('rfq-service', 'TIMEOUT'),
      );
    }
    return Promise.resolve(this.owners.get(rfqId) ?? null);
  }
}

export class FakeListingOwners implements ListingOwnerPort {
  readonly sellers = new Map<string, string>();
  unavailable = false;

  sellerOf(listingId: string): Promise<string | null> {
    if (this.unavailable) {
      return Promise.reject(
        new DependencyUnavailableError('product-service', 'TIMEOUT'),
      );
    }
    return Promise.resolve(this.sellers.get(listingId) ?? null);
  }
}

export class FakePush implements PushPort {
  readonly pushed: MessagePush[] = [];

  publish(push: MessagePush): void {
    this.pushed.push(push);
  }
}

export class FixedClock implements Clock {
  constructor(public current = new Date('2026-12-03T03:00:00.000Z')) {}

  now(): Date {
    return new Date(this.current);
  }
}

/** Ids 00000000-0000-4000-8000-000000000001, …0002, … in order. */
export class SequentialIds implements IdGenerator {
  private next = 1;

  newId(): string {
    return `00000000-0000-4000-8000-${String(this.next++).padStart(12, '0')}`;
  }
}
