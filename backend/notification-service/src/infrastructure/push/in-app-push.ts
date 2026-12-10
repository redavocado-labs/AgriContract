import type { IncomingMessage, Server } from 'node:http';
import type { Duplex } from 'node:stream';
import {
  Inject,
  Injectable,
  Logger,
  type OnApplicationShutdown,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { WebSocketServer, type WebSocket } from 'ws';
import type { InAppPush } from '../../application/in-app';
import type { InAppPushPort } from '../../application/ports/in-app.port';
import type { AppConfig } from '../../config/env.validation';
import { GatewayIdentityError, gatewayUserId } from '../http/gateway-identity';

/** subscribeNotificationPushes. */
export const SOCKET_PATH = '/ws/v1/notifications';
/** Pings find sockets the network dropped without a close. */
export const PING_INTERVAL_MS = 30_000;
/** Clients never send over the socket (§11.5): any frame closes it. */
const POLICY_VIOLATION = 1008;

/**
 * In-memory broker, one instance only (design §9, §11.5): several instances
 * would need a shared broker. No queue, no replay: a client that reconnects
 * calls listMyNotifications.
 */
export class InMemoryInAppPushBroker implements InAppPushPort {
  private readonly byUser = new Map<string, Set<(data: string) => void>>();

  subscribe(userId: string, send: (data: string) => void): () => void {
    let set = this.byUser.get(userId);
    if (!set) this.byUser.set(userId, (set = new Set()));
    set.add(send);
    return () => {
      set.delete(send);
      if (set.size === 0 && this.byUser.get(userId) === set) {
        this.byUser.delete(userId);
      }
    };
  }

  push(userId: string, message: InAppPush): void {
    const data = JSON.stringify(message);
    for (const send of this.byUser.get(userId) ?? []) {
      try {
        send(data);
      } catch {
        // A socket that just closed: the client resyncs on reconnect.
      }
    }
  }
}

export const IN_APP_PUSH_BROKER = Symbol('IN_APP_PUSH_BROKER');

/**
 * GET /ws/v1/notifications: push only, like /ws/v1/conversations. The
 * handshake carries the gateway identity as any HTTP request; the socket
 * then receives the caller's own pushes and nothing else.
 */
@Injectable()
export class NotificationSocketServer implements OnApplicationShutdown {
  private readonly logger = new Logger(NotificationSocketServer.name);
  private readonly wss = new WebSocketServer({
    noServer: true,
    maxPayload: 1024,
  });
  private readonly alive = new WeakSet<WebSocket>();
  private readonly gatewaySecret: string;
  private pinger?: NodeJS.Timeout;

  constructor(
    @Inject(IN_APP_PUSH_BROKER)
    private readonly broker: InMemoryInAppPushBroker,
    config: ConfigService<AppConfig, true>,
  ) {
    this.gatewaySecret = config.get('gatewayInternalSecret', { infer: true });
  }

  attach(server: Server): void {
    server.on(
      'upgrade',
      (req: IncomingMessage, socket: Duplex, head: Buffer) => {
        if ((req.url ?? '').split('?')[0] !== SOCKET_PATH) {
          socket.destroy();
          return;
        }
        let userId: string;
        try {
          userId = gatewayUserId(req.headers, this.gatewaySecret);
        } catch (err) {
          if (!(err instanceof GatewayIdentityError)) {
            this.logger.error('Websocket handshake failed');
          }
          socket.end(
            'HTTP/1.1 401 Unauthorized\r\nConnection: close\r\nContent-Length: 0\r\n\r\n',
          );
          return;
        }
        this.wss.handleUpgrade(req, socket, head, (ws) => {
          this.alive.add(ws);
          const unsubscribe = this.broker.subscribe(userId, (data) =>
            ws.send(data),
          );
          ws.on('pong', () => this.alive.add(ws));
          ws.on('message', () => ws.close(POLICY_VIOLATION, 'push only'));
          ws.on('close', unsubscribe);
          ws.on('error', () => ws.terminate());
        });
      },
    );
    this.pinger = setInterval(() => this.ping(), PING_INTERVAL_MS);
    this.pinger.unref();
  }

  onApplicationShutdown(): void {
    clearInterval(this.pinger);
    for (const client of this.wss.clients) client.terminate();
    this.wss.close();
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
