import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  EVIDENCE_REQUEST_ID,
  PROPOSAL_RECIPIENT,
  evidenceCommand,
  replacementCommand,
} from '../../../test/support/commands';
import { NotificationStatus } from '../../domain/notification-log';
import { EVIDENCE_DOCUMENT_REQUEST_STAGES } from '../commands';
import { NotificationSender } from '../notification-sender';
import {
  NotifyEvidenceDocumentRequestUseCase,
  evidenceDocumentRequestBody,
} from './notify-evidence-document-request.use-case';
import {
  NotifyMutualReplacementProposedUseCase,
  mutualReplacementProposedBody,
} from './notify-mutual-replacement-proposed.use-case';

const WEB = 'https://app.agricontract.test';
const CONTRACT_ID = replacementCommand().contractId;
const LINK = `${WEB}/contracts/${CONTRACT_ID}`;
const OTHER_EVENT = '8e9d0c1b-2a3f-4e4d-9c6b-7a8f9e0d1c2b';

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const sender = new NotificationSender(logs, email, {
    logger: { error: () => undefined },
  });
  return {
    logs,
    email,
    replacement: new NotifyMutualReplacementProposedUseCase(sender, WEB),
    evidence: new NotifyEvidenceDocumentRequestUseCase(sender, WEB),
  };
}

const expectWidth = (body: string) => {
  for (const line of body.split('\n')) {
    if (line !== LINK) expect(line.length).toBeLessThanOrEqual(76);
  }
};

describe('NotifyMutualReplacementProposedUseCase', () => {
  it('mails the other party once, however often the command is delivered', async () => {
    const { logs, email, replacement } = setup();
    const command = replacementCommand();

    await replacement.execute(command);
    await replacement.execute(command);

    expect(email.sent.map((m) => [m.to, m.subject])).toEqual([
      [
        PROPOSAL_RECIPIENT.email,
        `[AgriContract] Đề nghị thay thế hợp đồng ${CONTRACT_ID}`,
      ],
    ]);
    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: PROPOSAL_RECIPIENT.email,
        notificationType: 'MUTUAL_REPLACEMENT_PROPOSED',
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      templateVersion: 'mutual-replacement-proposed/v1',
      recipientUserId: PROPOSAL_RECIPIENT.userId,
    });
  });

  it('names the proposer and the expiry, and links to the contract', () => {
    const body = mutualReplacementProposedBody(replacementCommand(), WEB);

    expect(body).toMatch(/^Bên mua đề nghị thay thế hợp đồng/);
    expect(body).toContain(
      `${LINK}\ntrước:\n04/12/2026 10:00:00 (giờ Việt Nam)\n`,
    );
    expect(
      mutualReplacementProposedBody(
        { ...replacementCommand(), proposedBy: 'SELLER' },
        WEB,
      ),
    ).toMatch(/^Bên bán đề nghị/);
    expectWidth(body);
  });
});

describe('NotifyEvidenceDocumentRequestUseCase', () => {
  it('mails once per request, stage and recipient, even under another eventId', async () => {
    const { logs, email, evidence } = setup();
    const to = evidenceCommand().recipients.map((r) => r.email);

    await evidence.execute(evidenceCommand());
    await evidence.execute({ ...evidenceCommand(), eventId: OTHER_EVENT });
    expect(email.sent.map((m) => m.to)).toEqual(to);

    await evidence.execute({ ...evidenceCommand(), stage: 'APPROVED' });
    await evidence.execute({ ...evidenceCommand(), requestId: OTHER_EVENT });
    expect(email.sent).toHaveLength(6);

    expect(
      logs.get({
        eventId: EVIDENCE_REQUEST_ID,
        recipientEmail: to[0],
        notificationType: 'EVIDENCE_DOCUMENTS_REQUESTED',
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      templateVersion: 'evidence-documents-requested/v1',
    });
  });

  it('one refused address does not hold back the other members', async () => {
    const { email, evidence } = setup();
    const [first, second] = evidenceCommand().recipients;
    email.failFor.add(first.email);

    await expect(evidence.execute(evidenceCommand())).rejects.toThrow();
    expect(email.sent.map((m) => m.to)).toEqual([second.email]);

    email.failFor.clear();
    await evidence.execute(evidenceCommand());
    expect(email.sent.map((m) => m.to)).toEqual([second.email, first.email]);
  });

  it.each([
    ['REQUESTED', 'Bên mua yêu cầu', 'Tổ chức của bạn quyết định'],
    ['APPROVED', 'Bên bán đã chấp thuận', 'bản bổ sung có kèm giấy tờ gốc'],
    ['DECLINED', 'Bên bán đã từ chối', 'Gói bằng chứng hiện có không thay đổi'],
  ] as const)('%s has its own subject and text', async (stage, who, text) => {
    const { email, evidence } = setup();

    await evidence.execute({ ...evidenceCommand(), stage });

    const { subject, body } = email.sent[0];
    expect(subject).toContain(who);
    expect(body).toMatch(new RegExp(`^${who}`));
    expect(body).toContain(text);
    expect(body).toContain(LINK);
    expect(body).toContain(EVIDENCE_REQUEST_ID);
    expectWidth(body);
  });

  it('covers every stage of the command', () => {
    const bodies = EVIDENCE_DOCUMENT_REQUEST_STAGES.map((stage) =>
      evidenceDocumentRequestBody({ ...evidenceCommand(), stage }, WEB),
    );
    expect(new Set(bodies).size).toBe(3);
  });
});
