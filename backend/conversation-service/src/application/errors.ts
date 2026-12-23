/**
 * Errors the HTTP layer turns into an ErrorEnvelope. Messages are fixed texts
 * or ids: never message text, names or anything a user typed.
 */
export abstract class ConversationError extends Error {
  abstract readonly status: number;

  constructor(
    readonly code: string,
    message: string,
  ) {
    super(message);
    this.name = new.target.name;
  }
}

/** 400 */
export class ValidationError extends ConversationError {
  readonly status = 400;

  constructor(readonly problems: readonly string[]) {
    super('VALIDATION_ERROR', problems.join('; '));
  }
}

/** 403: role, membership or permission refused. */
export class AccessDeniedError extends ConversationError {
  readonly status = 403;
}

/**
 * 404: no such conversation, or one the caller's organization may not see
 * (a seller before the buyer replied, D130): the two look the same.
 */
export class ConversationNotFoundError extends ConversationError {
  readonly status = 404;

  constructor(conversationId: string) {
    super('CONVERSATION_NOT_FOUND', `Conversation ${conversationId} not found`);
  }
}

/** 404: product-service knows no such listing. */
export class ListingNotFoundError extends ConversationError {
  readonly status = 404;

  constructor(listingId: string) {
    super('LISTING_NOT_FOUND', `Listing ${listingId} not found`);
  }
}

/** 409: the state does not allow this. */
export class StateConflictError extends ConversationError {
  readonly status = 409;
}

/** 503: a service this one must ask did not answer; fail-closed. */
export class DependencyUnavailableError extends ConversationError {
  readonly status = 503;

  constructor(dependency: string, reason: string) {
    super('DEPENDENCY_UNAVAILABLE', `${dependency} unavailable (${reason})`);
  }
}
