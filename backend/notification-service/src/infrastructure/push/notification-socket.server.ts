import type { IncomingMessage, Server } from 'node:http';
import type { Duplex } from 'node:stream';
import {
  Inject,
  Injectable,
  Logger,
  type OnApplicationShutdown,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import {
  requestCorrelationId,
  runWithCorrelationId,
} from '@agricontract/eventing';
import { WebSocketServer, type WebSocket } from 'ws';
import type { AppConfig } from '../../config/env.validation';
import { GatewayIdentityError, gatewayUserId } from '../http/gateway-identity';
import { IN_APP_PUSH_BROKER, InMemoryInAppPushBroker } from './in-app-push';

/** subscribeNotificationPushes. */
export const SOCKET_PATH = '/ws/v1/notifications';
/** Pings find sockets the network dropped without a close. */
export const PING_INTERVAL_MS = 30_000;
/** Clients never send over the socket (§11.5): any frame closes it. */
const POLICY_VIOLATION = 1008;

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
            // An upgrade does not go through the HTTP middleware.
            runWithCorrelationId(requestCorrelationId(req), () =>
              this.logger.error('Websocket handshake failed'),
            );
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
