import type { MessagePush, PushPort } from '../../application/ports';

/** One open websocket, as the broker sees it. */
export interface PushSubscriber {
  readonly userId: string;
  readonly organizationId: string;
  send(data: string): void;
}

/**
 * In-memory broker (design §3, Known Limitation): one instance only. Several
 * instances would need a shared broker such as RabbitMQ. Pushes carry ids
 * only; the client reads the message through REST, which checks access again.
 */
export class InMemoryPushBroker implements PushPort {
  private readonly byOrganization = new Map<string, Set<PushSubscriber>>();

  subscribe(subscriber: PushSubscriber): () => void {
    let set = this.byOrganization.get(subscriber.organizationId);
    if (!set) {
      set = new Set();
      this.byOrganization.set(subscriber.organizationId, set);
    }
    set.add(subscriber);
    return () => {
      const current = this.byOrganization.get(subscriber.organizationId);
      current?.delete(subscriber);
      if (current?.size === 0) {
        this.byOrganization.delete(subscriber.organizationId);
      }
    };
  }

  /** Open sockets, for the health of the push channel and tests. */
  get subscribers(): number {
    let n = 0;
    for (const set of this.byOrganization.values()) n += set.size;
    return n;
  }

  publish(push: MessagePush): void {
    const data = JSON.stringify({
      conversationId: push.conversationId,
      messageId: push.messageId,
      sequence: push.sequence,
    });
    for (const organizationId of new Set(push.audience)) {
      for (const subscriber of this.byOrganization.get(organizationId) ?? []) {
        try {
          subscriber.send(data);
        } catch {
          // A socket that just closed: the client fetches with afterSequence on reconnect.
        }
      }
    }
  }
}
