const compositionRoot = '^src/(?:config(?:/|$)|[^/]+\\.ts$)';
const sharedEventing = '^\\.\\./shared/node-eventing/';
const sharedEventingPackage = '(?:^|/)node_modules/@agricontract/eventing(?:/|$)';
// #874: controllers, consumers, scheduled jobs and pollers. Name an inbound adapter after its kind
// (*.controller.ts, *.consumer.ts, *Job.ts, *-poller.ts, *-scheduler.ts) so the rule can see it.
const inboundAdapter = '^src/infrastructure/.*(?:controller|[Cc]onsumers?|[Jj]ob|[Pp]oller|[Ss]cheduler)\\.ts$';
const portsAndRepositories = ['^src/application/(?:ports?/|port\\.ts$)', '^src/domain/.*[Rr]epositor[^/]*$'];
const frameworkPackages =
  '(?:@nestjs|@golevelup|@aws-sdk)/|(?:@agricontract/eventing|mysql2|typeorm|knex|amqplib|amqp-connection-manager|nodemailer|ioredis|redis|cheerio)(?:/|$)';

module.exports = {
  forbidden: [
    {
      name: 'domain-not-to-outer',
      severity: 'error',
      from: { path: '^src/domain/' },
      to: { path: ['^src/(?:application|infrastructure)/', compositionRoot] },
    },
    {
      name: 'domain-no-framework',
      severity: 'error',
      from: { path: '^src/domain/' },
      to: { path: [`(?:^|/)node_modules/(?:${frameworkPackages})`, sharedEventing] },
    },
    {
      name: 'application-not-to-infra',
      severity: 'error',
      from: { path: '^src/application/' },
      to: { path: ['^src/infrastructure/', compositionRoot] },
    },
    {
      // Use cases take application commands and reach messaging through their own ports (CLAUDE.md consumer
      // pattern); envelopes, outbox and processed_event stay in infrastructure.
      name: 'application-no-eventing',
      severity: 'error',
      from: { path: '^src/application/' },
      to: { path: [sharedEventingPackage, sharedEventing] },
    },
    {
      // #874: an inbound adapter only calls use cases. Violations present when the rule landed are listed in
      // .dependency-cruiser-known-violations.json; fixing one means regenerating that file (npm run arch:baseline).
      name: 'inbound-adapter-calls-use-cases-only',
      severity: 'error',
      from: { path: inboundAdapter },
      to: { path: portsAndRepositories },
    },
    {
      name: 'no-circular',
      severity: 'error',
      from: {},
      to: { circular: true },
    },
  ],
  // src/config and source files at the root of src are composition roots.
  // They may wire any layer. Domain and application cannot import them.
  options: {
    doNotFollow: { path: `(^|/)node_modules/|${sharedEventing}` },
    exclude: { path: '(^|/)test/|\\.(?:int-)?spec\\.ts$' },
    tsPreCompilationDeps: true,
  },
};
