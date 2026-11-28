/** A report query parameter that is missing or malformed (400 VALIDATION_ERROR at the HTTP boundary). */
export class InvalidReportQuery extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'InvalidReportQuery';
  }
}

/** The database is not reachable yet (the service is still starting): 503, the caller may retry. */
export class ReportsUnavailable extends Error {
  constructor() {
    super('Reports are not available while the service is starting');
    this.name = 'ReportsUnavailable';
  }
}
