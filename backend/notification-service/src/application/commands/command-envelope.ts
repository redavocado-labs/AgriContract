/** What every envelope command takes from its envelope. */
export interface CommandEnvelope {
  /** The envelope's eventId: the dedup key's event (design §5). */
  eventId: string;
  /**
   * The envelope's occurredAt (RFC 3339): when the producer recorded the
   * fact. The in-app row's created_at (design §11.3), not the consume time.
   */
  occurredAt: string;
}
