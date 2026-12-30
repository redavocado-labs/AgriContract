import type { CommandEnvelope } from './command-envelope';
import type { NotificationRecipient } from './notification-recipient';

export const EVIDENCE_DOCUMENT_REQUEST_STAGES = [
  'REQUESTED',
  'APPROVED',
  'DECLINED',
] as const;
export type EvidenceDocumentRequestStage =
  (typeof EVIDENCE_DOCUMENT_REQUEST_STAGES)[number];

/**
 * `notification.evidence_document_request_requested`
 * (notification-commands.yaml `evidenceDocumentRequestRequested`, D135),
 * published by audit-service about the original plot documents of an EUDR
 * evidence package (hash-chain design §8): REQUESTED goes to the seller
 * organisation, its decision, APPROVED or DECLINED, to the buyer.
 */
export interface EvidenceDocumentRequestRequestedCommand extends CommandEnvelope {
  packageId: string;
  requestId: string;
  contractId: string;
  stage: EvidenceDocumentRequestStage;
  recipients: NotificationRecipient[];
}
