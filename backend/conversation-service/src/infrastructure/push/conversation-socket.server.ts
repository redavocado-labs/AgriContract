import type { IncomingMessage, Server } from 'node:http';
import type { Duplex } from 'node:stream';
import { Logger } from '@nestjs/common';
import {
  requestCorrelationId,
  runWithCorrelationId,
} from '@agricontract/eventing';
import { WebSocketServer, type WebSocket } from 'ws';
import type { ConversationUseCases } from '../../application/conversation.use-cases';
import { ConversationError } from '../../application/errors';
import { GatewayIdentityError, authenticate } from '../http/auth';
import type { InMemoryPushBroker } from './push-broker';

/** subscribeConversationPushes. */
export const SOCKET_PATH = '/ws/v1/conversations';
/** Pings find sockets the network dropped without a close. */
export const PING_INTERVAL_MS = 30_000;
/** Clients never send over the socket (D131): any frame closes it. */
const POLICY_VIOLATION = 1008;

/**
 * The push-only websocket (design §3). The handshake carries the gateway
 * identity like any HTTP request; the caller must be a member of an
 * organization. The socket then receives `{conversationId, messageId,
 * sequence}` for the messages its organization may see, and nothing else.
 */
export class ConversationSocketServer {
  private readonly logger = new Logger(ConversationSocketServer.name);
  private readonly wss = new WebSocketServer({
    noServer: true,
    maxPayload: 1024,
  });
  private readonly alive = new WeakSet<WebSocket>();
  private pinger?: NodeJS.Timeout;

  constructor(
    private readonly broker: InMemoryPushBroker,
    private readonly conversations: ConversationUseCases,
    private readonly gatewaySecret: string,
  ) {}

  attach(server: Server): void {
    server.on(
      'upgrade',
      (req: IncomingMessage, socket: Duplex, head: Buffer) => {
        const path = (req.url ?? '').split('?')[0];
        if (path !== SOCKET_PATH) {
          socket.destroy();
          return;
        }
        // An upgrade does not go through the HTTP middleware.
        void runWithCorrelationId(requestCorrelationId(req), () =>
          this.handshake(req, socket, head),
        );
      },
    );
    this.pinger = setInterval(() => this.ping(), PING_INTERVAL_MS);
    this.pinger.unref();
  }

  /** Closes every socket (clients reconnect and catch up with afterSequence). */
  close(): void {
    clearInterval(this.pinger);
    for (const client of this.wss.clients) client.terminate();
    this.wss.close();
  }

  private async handshake(
    req: IncomingMessage,
    socket: Duplex,
    head: Buffer,
  ): Promise<void> {
    let organizationId: string;
    let userId: string;
    try {
      const actor = authenticate(req.headers, this.gatewaySecret);
      organizationId = await this.conversations.subscriberOrganization(actor);
      userId = actor.userId;
    } catch (err) {
      const status =
        err instanceof GatewayIdentityError
          ? 401
          : err instanceof ConversationError
            ? err.status
            : 500;
      if (status >= 500) {
        this.logger.error(
          `Websocket handshake failed: ${err instanceof Error ? err.message : String(err)}`,
        );
      }
      socket.end(
        `HTTP/1.1 ${status} ${STATUS_TEXT[status] ?? 'Error'}\r\nConnection: close\r\nContent-Length: 0\r\n\r\n`,
      );
      return;
    }

    this.wss.handleUpgrade(req, socket, head, (ws) => {
      this.alive.add(ws);
      const unsubscribe = this.broker.subscribe({
        userId,
        organizationId,
        send: (data) => ws.send(data),
      });
      ws.on('pong', () => this.alive.add(ws));
      ws.on('message', () => ws.close(POLICY_VIOLATION, 'push only'));
      ws.on('close', unsubscribe);
      ws.on('error', () => ws.terminate());
    });
  }

  private ping(): void {
    for (const ws of this.wss.clients) {
      if (!this.alive.has(ws)) {
        ws.terminate();
        continue;
      }
      this.alive.delete(ws);
      ws.ping();
    }
  }
}

const STATUS_TEXT: Record<number, string> = {
  401: 'Unauthorized',
  403: 'Forbidden',
  500: 'Internal Server Error',
  503: 'Service Unavailable',
};
