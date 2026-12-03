import {
  Body,
  Controller,
  Get,
  Headers,
  HttpCode,
  Inject,
  Param,
  Post,
  Query,
  Req,
  Res,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import type { Request, Response } from 'express';
import type { Actor } from '../../application/access';
import {
  ConversationUseCases,
  parseSendMessageRequest,
  type PageView,
} from '../../application/conversation.use-cases';
import { ValidationError } from '../../application/errors';
import { StaffUseCases } from '../../application/staff.use-cases';
import type { ConversationView, MessageView } from '../../application/views';
import type { AppConfig } from '../../config/env.validation';
import { authenticate } from './auth';
import {
  idempotencyKey,
  integerParam,
  optionalUuid,
  rangeOf,
  strictObject,
  uuidParam,
} from './request-parsing';

abstract class GatewayController {
  constructor(protected readonly config: ConfigService<AppConfig, true>) {}

  protected actor(req: Request): Actor {
    return authenticate(
      req.headers,
      this.config.get('gatewaySecret', { infer: true }),
    );
  }
}

/** /api/v1/conversations/** (supplementary-services-api.yaml, BUYER and SELLER). */
@Controller('api/v1/conversations')
export class ConversationsController extends GatewayController {
  constructor(
    config: ConfigService<AppConfig, true>,
    @Inject(ConversationUseCases)
    private readonly useCases: ConversationUseCases,
  ) {
    super(config);
  }

  @Get()
  list(
    @Req() req: Request,
    @Query() query: Record<string, unknown>,
  ): Promise<PageView> {
    const actor = this.actor(req);
    return this.useCases.list(
      actor,
      {
        rfqId: optionalUuid(query, 'rfqId'),
        contractId: optionalUuid(query, 'contractId'),
      },
      integerParam(query, 'page', 0, 10_000, 0) ?? 0,
      integerParam(query, 'size', 1, 100, 20) ?? 20,
    );
  }

  /** openRfqConversation: 201 when created, 200 with the one that exists. */
  @Post()
  async open(
    @Req() req: Request,
    @Res({ passthrough: true }) res: Response,
    @Headers('idempotency-key') key: unknown,
    @Body() body: unknown,
  ): Promise<ConversationView> {
    const actor = this.actor(req);
    idempotencyKey(key);
    const value = strictObject(
      body,
      ['rfqId', 'listingId'],
      ['rfqId', 'listingId'],
    );
    const { created, conversation } = await this.useCases.openRfqConversation(
      actor,
      uuidParam(value.rfqId, 'rfqId'),
      uuidParam(value.listingId, 'listingId'),
    );
    res.status(created ? 201 : 200);
    return conversation;
  }

  @Get('unread-count')
  unreadCount(@Req() req: Request): Promise<{ unread: number }> {
    return this.useCases.unreadCount(this.actor(req));
  }

  @Get(':conversationId')
  get(
    @Req() req: Request,
    @Param('conversationId') id: string,
  ): Promise<ConversationView> {
    const actor = this.actor(req);
    return this.useCases.get(actor, uuidParam(id, 'conversationId'));
  }

  @Get(':conversationId/messages')
  messages(
    @Req() req: Request,
    @Param('conversationId') id: string,
    @Query() query: Record<string, unknown>,
  ): Promise<MessageView[]> {
    const actor = this.actor(req);
    return this.useCases.messages(
      actor,
      uuidParam(id, 'conversationId'),
      rangeOf(query),
    );
  }

  /** sendConversationMessage: 201, also when the same Idempotency-Key and body are sent again. */
  @Post(':conversationId/messages')
  @HttpCode(201)
  async send(
    @Req() req: Request,
    @Param('conversationId') id: string,
    @Headers('idempotency-key') key: unknown,
    @Body() body: unknown,
  ): Promise<MessageView> {
    const actor = this.actor(req);
    const conversationId = uuidParam(id, 'conversationId');
    const { message } = await this.useCases.send(
      actor,
      conversationId,
      idempotencyKey(key),
      parseSendMessageRequest(body),
    );
    return message;
  }

  @Post(':conversationId/read')
  @HttpCode(204)
  async markRead(
    @Req() req: Request,
    @Param('conversationId') id: string,
    @Headers('idempotency-key') key: unknown,
    @Body() body: unknown,
  ): Promise<void> {
    const actor = this.actor(req);
    const conversationId = uuidParam(id, 'conversationId');
    idempotencyKey(key);
    const { lastReadSequence } = strictObject(
      body,
      ['lastReadSequence'],
      ['lastReadSequence'],
    );
    if (
      typeof lastReadSequence !== 'number' ||
      !Number.isSafeInteger(lastReadSequence) ||
      lastReadSequence < 0
    ) {
      throw new ValidationError([
        'field "lastReadSequence" must be an integer of 0 or more',
      ]);
    }
    await this.useCases.markRead(actor, conversationId, lastReadSequence);
  }
}

/** /api/v1/admin/conversations/** (OPERATOR, ARBITRATOR; design §2.4). */
@Controller('api/v1/admin/conversations')
export class AdminConversationsController extends GatewayController {
  constructor(
    config: ConfigService<AppConfig, true>,
    @Inject(StaffUseCases) private readonly staff: StaffUseCases,
  ) {
    super(config);
  }

  @Get()
  list(
    @Req() req: Request,
    @Query() query: Record<string, unknown>,
  ): Promise<ConversationView[]> {
    const actor = this.actor(req);
    const contractId = optionalUuid(query, 'contractId');
    if (contractId === null) {
      throw new ValidationError(['contractId is required']);
    }
    return this.staff.conversationsOfContract(actor, contractId);
  }

  @Get(':conversationId/messages')
  read(
    @Req() req: Request,
    @Param('conversationId') id: string,
    @Query() query: Record<string, unknown>,
  ): Promise<MessageView[]> {
    const actor = this.actor(req);
    const reason: unknown = Array.isArray(query.reason)
      ? (query.reason as unknown[])[0]
      : query.reason;
    if (typeof reason !== 'string') {
      throw new ValidationError(['reason is required']);
    }
    return this.staff.readForDispute(
      actor,
      uuidParam(id, 'conversationId'),
      reason,
      rangeOf(query),
    );
  }
}
