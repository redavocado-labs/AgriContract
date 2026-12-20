import type { CommandEnvelope } from './command-envelope';

/**
 * Why the Operator reviews the plot: the contract's `reasons` enum (D104;
 * PROVINCE_MISMATCH added by D107).
 */
export const PLOT_EVIDENCE_REASONS = [
  'OVERLAP',
  'DUPLICATE',
  'FOREST_RISK',
  'PROVINCE_MISMATCH',
] as const;
export type PlotEvidenceReason = (typeof PLOT_EVIDENCE_REASONS)[number];

/** The contract's `operatorNote`: 1 to 1000 characters. */
export const PLOT_EVIDENCE_NOTE_MAX_LENGTH = 1000;

/**
 * `notification.plot_evidence_requested` (notification-commands.yaml
 * `plotEvidenceRequested`, D104), published by product-service once per
 * REQUEST_EVIDENCE decision of the Operator on a plot review (UC12, MSG26;
 * product design §2.3c). The seller is asked for a cadastral extract (UC10)
 * or a field photo (UC11) for that plot.
 *
 * One address, `recipientEmail`; there is no `payload.recipients`. `eventId`
 * is the envelope's: the dedup key's event (design §5), so a second request
 * on the same plot is a new command and a second email.
 */
export interface PlotEvidenceRequestedCommand extends CommandEnvelope {
  registryEntryId: string;
  /** The seller's own label for the plot, shown as sent. */
  householdLabel: string;
  userId: string;
  recipientEmail: string;
  /** At least one; the contract does not forbid repeats. */
  reasons: PlotEvidenceReason[];
  /** The Operator's free text, never logged. */
  operatorNote: string;
  requestedAt: string;
}
