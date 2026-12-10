import { InvalidPageRequestError } from './file-errors';
import type {
  IntakeFailureReader,
  IntakeFailureRow,
} from './ports/intake-failures.port';

export interface IntakeFailurePage {
  content: IntakeFailureRow[];
  page: number;
  size: number;
  totalElements: number;
}

/**
 * listEmailIntakeFailures (supplementary-services-api.yaml, file-service
 * design §4.1): what the intake bridge could not store, newest first, so the
 * OPERATOR can follow it up with the sender. page from 0, size 1 to 100.
 */
export class ListIntakeFailuresUseCase {
  constructor(private readonly failures: IntakeFailureReader) {}

  async execute(
    rawPage: string | undefined,
    rawSize: string | undefined,
  ): Promise<IntakeFailurePage> {
    const problems: string[] = [];
    const int = (
      raw: string | undefined,
      name: string,
      fallback: number,
      max: number,
      min: number,
    ) => {
      if (raw === undefined) return fallback;
      const n = /^\d+$/.test(raw) ? Number(raw) : NaN;
      if (!(n >= min && n <= max))
        problems.push(`${name} must be an integer from ${min} to ${max}`);
      return n;
    };
    const page = int(rawPage, 'page', 0, Number.MAX_SAFE_INTEGER, 0);
    const size = int(rawSize, 'size', 20, 100, 1);
    if (problems.length > 0) throw new InvalidPageRequestError(problems);
    return { ...(await this.failures.page(page, size)), page, size };
  }
}
