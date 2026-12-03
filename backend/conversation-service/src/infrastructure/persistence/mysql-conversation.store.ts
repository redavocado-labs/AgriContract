import { Inject, Injectable } from '@nestjs/common';
import type { Pool, PoolConnection, RowDataPacket } from 'mysql2/promise';
import type { ContractStatus, Conversation } from '../../domain/conversation';
import type { Message } from '../../domain/message';
import type {
  ConversationFilter,
  ConversationStore,
  ConversationTx,
  LinkedContract,
  MessageRange,
  RfqReference,
  StaffReadAudit,
  StoredMessage,
} from '../../application/ports';
import { MYSQL_POOL } from './mysql.provider';

/** What mysql2's pool and connections share: `query`. */
export interface Queryable {
  query(sql: string, values?: unknown[]): Promise<[unknown, unknown]>;
}

const CONVERSATION_COLUMNS = `conversation_id, buyer_organization_id, seller_organization_id, rfq_id,
  origin, seller_visible, status, last_sequence, last_message_at, created_at`;

const MESSAGE_COLUMNS = `message_id, conversation_id, sequence, type, sender_user_id,
  sender_organization_id, text, listing_id, system_event, contract_id, rfq_version, match_score,
  content_hash, prev_hash, idempotency_key, request_hash, created_at`;

/** Seen by the organization: the buyer always, the seller once visible. */
const VISIBLE_TO = `(c.buyer_organization_id = ? OR (c.seller_organization_id = ? AND c.seller_visible))`;

const toConversation = (row: RowDataPacket): Conversation => ({
  conversationId: row.conversation_id as string,
  buyerOrganizationId: row.buyer_organization_id as string,
  sellerOrganizationId: row.seller_organization_id as string,
  rfqId: (row.rfq_id as string | null) ?? null,
  origin: row.origin as Conversation['origin'],
  sellerVisible: Boolean(row.seller_visible),
  status: row.status as Conversation['status'],
  lastSequence: Number(row.last_sequence),
  lastMessageAt: (row.last_message_at as Date | null) ?? null,
  createdAt: row.created_at as Date,
});

const toMessage = (row: RowDataPacket): StoredMessage => ({
  messageId: row.message_id as string,
  conversationId: row.conversation_id as string,
  sequence: Number(row.sequence),
  type: row.type as Message['type'],
  senderUserId: (row.sender_user_id as string | null) ?? null,
  senderOrganizationId: (row.sender_organization_id as string | null) ?? null,
  text: (row.text as string | null) ?? null,
  listingId: (row.listing_id as string | null) ?? null,
  systemEvent: (row.system_event as Message['systemEvent']) ?? null,
  contractId: (row.contract_id as string | null) ?? null,
  rfqVersion: row.rfq_version === null ? null : Number(row.rfq_version),
  matchScore: (row.match_score as string | null) ?? null,
  contentHash: row.content_hash as string,
  prevHash: row.prev_hash as string,
  idempotencyKey: (row.idempotency_key as string | null) ?? null,
  requestHash: (row.request_hash as string | null) ?? null,
  createdAt: row.created_at as Date,
});

const isDuplicate = (err: unknown, key: string): boolean =>
  (err as { code?: unknown }).code === 'ER_DUP_ENTRY' &&
  String((err as { message?: unknown }).message).includes(key);

/** ConversationTx on one mysql2 connection (or the pool, for reads). */
export class MysqlConversationTx implements ConversationTx {
  constructor(private readonly db: Queryable) {}

  private async rows(sql: string, values: unknown[] = []) {
    const [rows] = await this.db.query(sql, values);
    return rows as RowDataPacket[];
  }

  private async run(sql: string, values: unknown[]): Promise<void> {
    await this.db.query(sql, values);
  }

  private async conversations(
    where: string,
    values: unknown[],
    forUpdate: boolean,
  ): Promise<Conversation[]> {
    return (
      await this.rows(
        `SELECT ${CONVERSATION_COLUMNS} FROM conversation c WHERE ${where}
         ORDER BY c.created_at, c.conversation_id${forUpdate ? ' FOR UPDATE' : ''}`,
        values,
      )
    ).map(toConversation);
  }

  async findConversation(
    conversationId: string,
    forUpdate = false,
  ): Promise<Conversation | null> {
    const [found] = await this.conversations(
      'c.conversation_id = ?',
      [conversationId],
      forUpdate,
    );
    return found ?? null;
  }

  async findByRfqAndSeller(
    rfqId: string,
    sellerOrganizationId: string,
    forUpdate = false,
  ): Promise<Conversation | null> {
    const [found] = await this.conversations(
      'c.rfq_id = ? AND c.seller_organization_id = ?',
      [rfqId, sellerOrganizationId],
      forUpdate,
    );
    return found ?? null;
  }

  conversationsOfRfq(
    rfqId: string,
    forUpdate = false,
  ): Promise<Conversation[]> {
    return this.conversations('c.rfq_id = ?', [rfqId], forUpdate);
  }

  async insertConversation(c: Conversation): Promise<'INSERTED' | 'DUPLICATE'> {
    try {
      await this.run(
        `INSERT INTO conversation (conversation_id, buyer_organization_id, seller_organization_id,
           rfq_id, origin, seller_visible, status, last_sequence, last_message_at, created_at, updated_at)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
        [
          c.conversationId,
          c.buyerOrganizationId,
          c.sellerOrganizationId,
          c.rfqId,
          c.origin,
          c.sellerVisible,
          c.status,
          c.lastSequence,
          c.lastMessageAt,
          c.createdAt,
          c.createdAt,
        ],
      );
      return 'INSERTED';
    } catch (err) {
      if (isDuplicate(err, 'uk_conversation_rfq_seller')) return 'DUPLICATE';
      throw err;
    }
  }

  async updateConversation(
    conversationId: string,
    patch: Partial<
      Pick<
        Conversation,
        'sellerVisible' | 'status' | 'lastSequence' | 'lastMessageAt'
      >
    >,
    now: Date,
  ): Promise<void> {
    const columns: Record<string, unknown> = {
      seller_visible: patch.sellerVisible,
      status: patch.status,
      last_sequence: patch.lastSequence,
      last_message_at: patch.lastMessageAt,
    };
    const set = Object.entries(columns).filter(([, v]) => v !== undefined);
    await this.run(
      `UPDATE conversation SET ${set.map(([k]) => `${k} = ?`).join(', ')}${
        set.length > 0 ? ', ' : ''
      }updated_at = ? WHERE conversation_id = ?`,
      [...set.map(([, v]) => v), now, conversationId],
    );
  }

  async findContract(contractId: string): Promise<LinkedContract | null> {
    const [row] = await this.rows(
      'SELECT contract_id, conversation_id, status FROM conversation_contract WHERE contract_id = ?',
      [contractId],
    );
    return row ? toContract(row) : null;
  }

  async contractsOf(conversationId: string): Promise<LinkedContract[]> {
    return (
      await this.rows(
        `SELECT contract_id, conversation_id, status FROM conversation_contract
         WHERE conversation_id = ? ORDER BY linked_at, contract_id`,
        [conversationId],
      )
    ).map(toContract);
  }

  linkContract(contract: LinkedContract, now: Date): Promise<void> {
    return this.run(
      `INSERT INTO conversation_contract (contract_id, conversation_id, status, linked_at, updated_at)
       VALUES (?, ?, ?, ?, ?)`,
      [contract.contractId, contract.conversationId, contract.status, now, now],
    );
  }

  setContractStatus(
    contractId: string,
    status: ContractStatus,
    now: Date,
  ): Promise<void> {
    return this.run(
      'UPDATE conversation_contract SET status = ?, updated_at = ? WHERE contract_id = ?',
      [status, now, contractId],
    );
  }

  async findMessage(
    conversationId: string,
    sequence: number,
  ): Promise<StoredMessage | null> {
    const [row] = await this.rows(
      `SELECT ${MESSAGE_COLUMNS} FROM message WHERE conversation_id = ? AND sequence = ?`,
      [conversationId, sequence],
    );
    return row ? toMessage(row) : null;
  }

  async findMessageByIdempotencyKey(
    conversationId: string,
    senderUserId: string,
    idempotencyKey: string,
  ): Promise<StoredMessage | null> {
    const [row] = await this.rows(
      `SELECT ${MESSAGE_COLUMNS} FROM message
       WHERE conversation_id = ? AND sender_user_id = ? AND idempotency_key = ?`,
      [conversationId, senderUserId, idempotencyKey],
    );
    return row ? toMessage(row) : null;
  }

  insertMessage(m: StoredMessage): Promise<void> {
    return this.run(
      `INSERT INTO message (${MESSAGE_COLUMNS})
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      [
        m.messageId,
        m.conversationId,
        m.sequence,
        m.type,
        m.senderUserId,
        m.senderOrganizationId,
        m.text,
        m.listingId,
        m.systemEvent,
        m.contractId,
        m.rfqVersion,
        m.matchScore,
        m.contentHash,
        m.prevHash,
        m.idempotencyKey,
        m.requestHash,
        m.createdAt,
      ],
    );
  }

  async messages(
    conversationId: string,
    range: MessageRange,
  ): Promise<Message[]> {
    if (range.afterSequence !== null) {
      return (
        await this.rows(
          `SELECT ${MESSAGE_COLUMNS} FROM message
           WHERE conversation_id = ? AND sequence > ? ORDER BY sequence LIMIT ?`,
          [conversationId, range.afterSequence, range.limit],
        )
      ).map(toMessage);
    }
    // The latest `limit` before beforeSequence (or of all), still ascending.
    return (
      await this.rows(
        `SELECT * FROM (
           SELECT ${MESSAGE_COLUMNS} FROM message
           WHERE conversation_id = ? AND sequence < ? ORDER BY sequence DESC LIMIT ?
         ) latest ORDER BY sequence`,
        [conversationId, range.beforeSequence ?? 2_147_483_647, range.limit],
      )
    ).map(toMessage);
  }

  async findRfq(rfqId: string): Promise<RfqReference | null> {
    const [row] = await this.rows(
      'SELECT rfq_id, buyer_organization_id, status, latest_version FROM rfq_reference WHERE rfq_id = ?',
      [rfqId],
    );
    return row
      ? {
          rfqId: row.rfq_id as string,
          buyerOrganizationId: row.buyer_organization_id as string,
          status: row.status as RfqReference['status'],
          latestVersion: Number(row.latest_version),
        }
      : null;
  }

  rememberRfq(rfq: RfqReference, now: Date): Promise<void> {
    return this.run(
      `INSERT INTO rfq_reference (rfq_id, buyer_organization_id, status, latest_version, updated_at)
       VALUES (?, ?, ?, ?, ?)
       ON DUPLICATE KEY UPDATE
         status = IF(status = 'CLOSED', 'CLOSED', VALUES(status)),
         latest_version = GREATEST(latest_version, VALUES(latest_version)),
         updated_at = VALUES(updated_at)`,
      [rfq.rfqId, rfq.buyerOrganizationId, rfq.status, rfq.latestVersion, now],
    );
  }

  async findListingSeller(listingId: string): Promise<string | null> {
    const [row] = await this.rows(
      'SELECT seller_organization_id FROM listing_reference WHERE listing_id = ?',
      [listingId],
    );
    return row ? (row.seller_organization_id as string) : null;
  }

  rememberListing(
    listingId: string,
    sellerOrganizationId: string,
    now: Date,
  ): Promise<void> {
    return this.run(
      `INSERT INTO listing_reference (listing_id, seller_organization_id, updated_at)
       VALUES (?, ?, ?)
       ON DUPLICATE KEY UPDATE seller_organization_id = VALUES(seller_organization_id),
         updated_at = VALUES(updated_at)`,
      [listingId, sellerOrganizationId, now],
    );
  }

  async readMarker(conversationId: string, userId: string): Promise<number> {
    const [row] = await this.rows(
      'SELECT last_read_sequence FROM conversation_read_marker WHERE conversation_id = ? AND user_id = ?',
      [conversationId, userId],
    );
    return row ? Number(row.last_read_sequence) : 0;
  }

  moveReadMarker(
    conversationId: string,
    userId: string,
    lastReadSequence: number,
    now: Date,
  ): Promise<void> {
    return this.run(
      `INSERT INTO conversation_read_marker (conversation_id, user_id, last_read_sequence, updated_at)
       VALUES (?, ?, ?, ?)
       ON DUPLICATE KEY UPDATE
         updated_at = IF(VALUES(last_read_sequence) > last_read_sequence, VALUES(updated_at), updated_at),
         last_read_sequence = GREATEST(last_read_sequence, VALUES(last_read_sequence))`,
      [conversationId, userId, lastReadSequence, now],
    );
  }

  async unreadIn(conversationId: string, userId: string): Promise<number> {
    const [row] = await this.rows(
      `SELECT COUNT(*) AS n FROM message m
       LEFT JOIN conversation_read_marker r ON r.conversation_id = m.conversation_id AND r.user_id = ?
       WHERE m.conversation_id = ? AND m.sequence > COALESCE(r.last_read_sequence, 0)
         AND (m.sender_user_id IS NULL OR m.sender_user_id <> ?)`,
      [userId, conversationId, userId],
    );
    return Number(row.n);
  }

  async unreadTotal(organizationId: string, userId: string): Promise<number> {
    const [row] = await this.rows(
      `SELECT COUNT(*) AS n FROM conversation c
       JOIN message m ON m.conversation_id = c.conversation_id
       LEFT JOIN conversation_read_marker r ON r.conversation_id = c.conversation_id AND r.user_id = ?
       WHERE ${VISIBLE_TO} AND m.sequence > COALESCE(r.last_read_sequence, 0)
         AND (m.sender_user_id IS NULL OR m.sender_user_id <> ?)`,
      [userId, organizationId, organizationId, userId],
    );
    return Number(row.n);
  }

  async rfqUpdatedSinceRead(
    conversationId: string,
    userId: string,
  ): Promise<boolean> {
    const [row] = await this.rows(
      `SELECT EXISTS (
         SELECT 1 FROM message m
         LEFT JOIN conversation_read_marker r ON r.conversation_id = m.conversation_id AND r.user_id = ?
         WHERE m.conversation_id = ? AND m.system_event = 'RFQ_UPDATED'
           AND m.sequence > COALESCE(r.last_read_sequence, 0)
       ) AS updated`,
      [userId, conversationId],
    );
    return Number(row.updated) === 1;
  }

  async conversationsOf(
    organizationId: string,
    filter: ConversationFilter,
    page: number,
    size: number,
  ): Promise<{ content: Conversation[]; total: number }> {
    const where = `${VISIBLE_TO}
      AND (? IS NULL OR c.rfq_id = ?)
      AND (? IS NULL OR EXISTS (SELECT 1 FROM conversation_contract cc
             WHERE cc.conversation_id = c.conversation_id AND cc.contract_id = ?))`;
    const values = [
      organizationId,
      organizationId,
      filter.rfqId,
      filter.rfqId,
      filter.contractId,
      filter.contractId,
    ];
    const [count] = await this.rows(
      `SELECT COUNT(*) AS n FROM conversation c WHERE ${where}`,
      values,
    );
    const content = (
      await this.rows(
        `SELECT ${CONVERSATION_COLUMNS} FROM conversation c WHERE ${where}
         ORDER BY COALESCE(c.last_message_at, c.created_at) DESC, c.conversation_id
         LIMIT ? OFFSET ?`,
        [...values, size, page * size],
      )
    ).map(toConversation);
    return { content, total: Number(count.n) };
  }

  conversationsOfContract(contractId: string): Promise<Conversation[]> {
    return this.conversations(
      'c.conversation_id IN (SELECT conversation_id FROM conversation_contract WHERE contract_id = ?)',
      [contractId],
      false,
    );
  }

  insertStaffReadAudit(audit: StaffReadAudit): Promise<void> {
    return this.run(
      `INSERT INTO staff_read_audit (conversation_id, staff_user_id, staff_roles, reason,
         open_dispute_contract_ids, after_sequence, before_sequence, max_messages, read_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      [
        audit.conversationId,
        audit.staffUserId,
        audit.staffRoles.join(','),
        audit.reason,
        JSON.stringify(audit.openDisputeContractIds),
        audit.range.afterSequence,
        audit.range.beforeSequence,
        audit.range.limit,
        audit.readAt,
      ],
    );
  }
}

const toContract = (row: RowDataPacket): LinkedContract => ({
  contractId: row.contract_id as string,
  conversationId: row.conversation_id as string,
  status: row.status as ContractStatus,
});

@Injectable()
export class MysqlConversationStore implements ConversationStore {
  constructor(@Inject(MYSQL_POOL) private readonly pool: Pool) {}

  /** The store's operations on a connection the caller's transaction owns (event consumer). */
  bind(connection: Queryable): ConversationTx {
    return new MysqlConversationTx(connection);
  }

  async inTransaction<T>(work: (tx: ConversationTx) => Promise<T>): Promise<T> {
    const connection: PoolConnection = await this.pool.getConnection();
    try {
      await connection.beginTransaction();
      const result = await work(new MysqlConversationTx(connection));
      await connection.commit();
      return result;
    } catch (err) {
      await connection.rollback().catch(() => undefined);
      throw err;
    } finally {
      connection.release();
    }
  }

  read<T>(work: (tx: ConversationTx) => Promise<T>): Promise<T> {
    return work(new MysqlConversationTx(this.pool));
  }
}
