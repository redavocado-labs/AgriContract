import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  PROPOSAL_RECIPIENT,
  proposalCommand,
} from '../../../test/support/commands';
import type {
  MutualTerminationProposedRequestedCommand,
  NotificationRecipient,
} from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyMutualTerminationProposedUseCase,
  mutualTerminationProposedBody,
} from './notify-mutual-termination-proposed.use-case';

const KIND = COMMAND_KINDS.mutualTerminationProposed;

const CONTRACT_ID = proposalCommand().contractId;

const OPERATOR: NotificationRecipient = {
  userId: null,
  email: 'ops@proposal.test',
  role: 'OPERATOR',
};

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyMutualTerminationProposedUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  );
  return { logs, email, useCase };
}

const withRecipients = (
  recipients: NotificationRecipient[],
): MutualTerminationProposedRequestedCommand => ({
  ...proposalCommand(),
  recipients,
});

describe('NotifyMutualTerminationProposedUseCase', () => {
  it('emails the other party at the address of the command', async () => {
    const { email, useCase } = setup();

    await useCase.execute(proposalCommand());

    expect(email.sent.map((m) => m.to)).toEqual([PROPOSAL_RECIPIENT.email]);
    expect(email.sent[0].subject).toBe(
      `[AgriContract] Proposal to end contract ${CONTRACT_ID}`,
    );
    expect(email.sent[0].body).toBe(
      mutualTerminationProposedBody(proposalCommand(), PROPOSAL_RECIPIENT),
    );
  });

  it('records the row with its type, template version and the recipient id', async () => {
    const { logs, useCase } = setup();
    const command = proposalCommand();

    await useCase.execute(command);

    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: PROPOSAL_RECIPIENT.email,
        notificationType: KIND.notificationType,
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      eventType: 'notification.mutual_termination_proposed_requested',
      notificationType: 'MUTUAL_TERMINATION_PROPOSED',
      templateVersion: 'mutual-termination-proposed/v1',
      recipientUserId: PROPOSAL_RECIPIENT.userId,
    });
  });

  it('a duplicate eventId sends once', async () => {
    const { email, useCase } = setup();

    await useCase.execute(proposalCommand());
    await useCase.execute(proposalCommand());

    expect(email.sent).toHaveLength(1);
  });

  it('a new proposal is a new command, and a new email', async () => {
    const { email, useCase } = setup();

    await useCase.execute(proposalCommand());
    await useCase.execute({
      ...proposalCommand(),
      eventId: '7f6e5d4c-3b2a-4190-8f7e-6d5c4b3a2f1e',
      proposalNumber: 2,
    });

    expect(email.sent).toHaveLength(2);
  });

  it('a failure rethrows and the redelivery sends only to who is not yet SENT', async () => {
    const { email, useCase } = setup();
    const command = withRecipients([PROPOSAL_RECIPIENT, OPERATOR]);
    email.failFor.add(OPERATOR.email);

    await expect(useCase.execute(command)).rejects.toThrow();
    expect(email.sent.map((m) => m.to)).toEqual([PROPOSAL_RECIPIENT.email]);

    email.failFor.clear();
    await useCase.execute(command);
    expect(email.sent.map((m) => m.to)).toEqual([
      PROPOSAL_RECIPIENT.email,
      OPERATOR.email,
    ]);
  });
});

describe('mutualTerminationProposedBody (mutual-termination-proposed/v1)', () => {
  it('tells the other party who proposed, what confirming means and until when', () => {
    expect(
      mutualTerminationProposedBody(proposalCommand(), PROPOSAL_RECIPIENT),
    ).toBe(
      [
        'The buyer has proposed to end the AgriContract contract',
        `${CONTRACT_ID} by mutual agreement.`,
        '',
        'Proposed at:',
        '2026-12-01 10:00:00 Vietnam time (2026-12-01T03:00:00.000Z UTC)',
        'This is proposal 1 of the 3 the buyer may make on this contract.',
        '',
        'If the proposal is confirmed, the contract ends with nobody at fault:',
        '- each deposit goes back to the party that paid it;',
        '- a milestone payment locked for a milestone not yet delivered goes',
        '  back to the buyer;',
        '- milestones already settled stay as they are;',
        '- no penalty is applied and neither reputation is affected.',
        '',
        'To accept, confirm the proposal on the contract in AgriContract',
        'before:',
        '2026-12-04 10:00:00 Vietnam time (2026-12-04T03:00:00.000Z UTC)',
        'If you do not confirm by then, the proposal lapses and the contract',
        'goes on as signed. You need to do nothing to refuse it.',
        '',
      ].join('\n'),
    );
  });

  it('names the seller and its proposal number when the seller proposed', () => {
    const body = mutualTerminationProposedBody(
      { ...proposalCommand(), proposedBy: 'SELLER', proposalNumber: 3 },
      { ...PROPOSAL_RECIPIENT, role: 'BUYER' },
    );

    expect(body).toContain('The seller has proposed to end');
    expect(body).toContain(
      'This is proposal 3 of the 3 the seller may make on this contract.',
    );
    expect(body).toContain('To accept, confirm the proposal');
  });

  it.each<[string, NotificationRecipient]>([
    ['an OPERATOR', OPERATOR],
    ['the proposer itself', { ...PROPOSAL_RECIPIENT, role: 'BUYER' }],
  ])('gives %s the facts without the "you can" lines', (_case, recipient) => {
    const body = mutualTerminationProposedBody(proposalCommand(), recipient);

    expect(body).not.toContain('To accept');
    expect(body).not.toContain('If you do not confirm');
    expect(body).toContain(
      [
        'The other party can confirm it until:',
        '2026-12-04 10:00:00 Vietnam time (2026-12-04T03:00:00.000Z UTC)',
        'If it is not confirmed by then, the proposal lapses and the contract',
        'goes on as signed.',
        '',
      ].join('\n'),
    );
  });

  it('converts instants sent with an offset', () => {
    const body = mutualTerminationProposedBody(
      {
        ...proposalCommand(),
        proposedAt: '2026-12-01T10:00:00+07:00',
        expiresAt: '2026-12-04T10:00:00+07:00',
      },
      PROPOSAL_RECIPIENT,
    );

    expect(body).toContain(
      '2026-12-01 10:00:00 Vietnam time (2026-12-01T03:00:00.000Z UTC)',
    );
    expect(body).toContain(
      '2026-12-04 10:00:00 Vietnam time (2026-12-04T03:00:00.000Z UTC)',
    );
  });

  it('names no party at fault and no penalty', () => {
    const body = mutualTerminationProposedBody(
      proposalCommand(),
      PROPOSAL_RECIPIENT,
    );

    expect(body).not.toMatch(/breach|forfeit|responsible/i);
  });

  it('keeps every line within 76 characters', () => {
    for (const recipient of [PROPOSAL_RECIPIENT, OPERATOR]) {
      const body = mutualTerminationProposedBody(
        { ...proposalCommand(), proposedBy: 'SELLER' },
        recipient,
      );
      for (const line of body.split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    }
  });
});
