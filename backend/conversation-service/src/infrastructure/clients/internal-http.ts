import { correlationHeaders } from '@agricontract/eventing';
import { DependencyUnavailableError } from '../../application/errors';

/** Inside the gateway's read timeout, so a slow dependency is a 503 the caller sees. */
export const INTERNAL_TIMEOUT_MS = 3_000;

export interface InternalHttpOptions {
  baseUrl: string;
  secret: string;
  /** Replaced in tests. */
  fetch?: typeof fetch;
  timeoutMs?: number;
}

export type InternalAnswer = { status: 200; body: unknown } | { status: 404 };

/**
 * GET of a service-to-service route (serviceAuth: X-Internal-Secret). 200 and
 * 404 are answers; anything else, a timeout or a body that is not JSON is
 * DependencyUnavailableError with a code that quotes nothing.
 */
export async function internalGet(
  options: InternalHttpOptions,
  dependency: string,
  path: string,
): Promise<InternalAnswer> {
  const doFetch = options.fetch ?? fetch;
  let response: Response;
  try {
    response = await doFetch(`${options.baseUrl}${path}`, {
      method: 'GET',
      headers: {
        Accept: 'application/json',
        'X-Internal-Secret': options.secret,
        ...correlationHeaders(),
      },
      signal: AbortSignal.timeout(options.timeoutMs ?? INTERNAL_TIMEOUT_MS),
    });
  } catch (err) {
    const name = (err as { name?: unknown } | null)?.name;
    throw new DependencyUnavailableError(
      dependency,
      name === 'TimeoutError' ? 'TIMEOUT' : 'NETWORK',
    );
  }
  if (response.status === 404) return { status: 404 };
  if (response.status !== 200) {
    throw new DependencyUnavailableError(dependency, `HTTP_${response.status}`);
  }
  try {
    return { status: 200, body: (await response.json()) as unknown };
  } catch {
    throw new DependencyUnavailableError(dependency, 'INVALID_RESPONSE');
  }
}
