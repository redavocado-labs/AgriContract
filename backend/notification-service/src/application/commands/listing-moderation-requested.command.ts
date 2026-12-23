import type { CommandEnvelope } from './command-envelope';

/** What the OPERATOR did to the listing: the contract's `action` enum (D158). */
export const LISTING_MODERATION_ACTIONS = ['SUSPENDED', 'UNSUSPENDED'] as const;
export type ListingModerationAction =
  (typeof LISTING_MODERATION_ACTIONS)[number];

/** The contract's `reason`: 1 to 500 characters. */
export const LISTING_MODERATION_REASON_MAX_LENGTH = 500;

/**
 * `notification.listing_moderation_requested` (notification-commands.yaml
 * `listingModerationRequested`, D158), published by product-service in the
 * transaction of suspendListing or unsuspendListing. It tells the seller
 * that the listing is hidden, or visible again, and why.
 *
 * One address, `recipientEmail`; there is no `payload.recipients`. `eventId`
 * is the envelope's: the dedup key's event (design §5), so every suspension
 * and every unsuspension is its own email.
 */
export interface ListingModerationRequestedCommand extends CommandEnvelope {
  listingId: string;
  /** The seller's own product name, shown as sent. */
  productName: string;
  userId: string;
  recipientEmail: string;
  action: ListingModerationAction;
  /** The OPERATOR's free text, required for both actions; never logged. */
  reason: string;
  /** The payload's own: when the OPERATOR acted. */
  occurredAt: string;
}
