import type { InAppPush } from '../../application/in-app';
import type { InAppPushPort } from '../../application/ports/in-app.port';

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
