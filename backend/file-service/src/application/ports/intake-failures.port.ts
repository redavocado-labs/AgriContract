export const INTAKE_FAILURE_READER = Symbol('INTAKE_FAILURE_READER');

/** One email_intake_failure row as the OPERATOR sees it (listEmailIntakeFailures). */
export interface IntakeFailureRow {
  id: string;
  /** V4 keeps none of the next three, so they are null until it does (raised on #905). */
  senderDomain: string | null;
  subject: string | null;
  attachmentName: string | null;
  reason: string;
  /** detected_at, ISO-8601 UTC. */
  receivedAt: string;
}

export interface IntakeFailureReader {
  /** Newest first. */
  page(
    page: number,
    size: number,
  ): Promise<{ content: IntakeFailureRow[]; totalElements: number }>;
}
