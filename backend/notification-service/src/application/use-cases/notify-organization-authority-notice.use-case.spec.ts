import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  ORG_MEMBER_NAME,
  ORG_NAME,
  ORG_REPRESENTATIVE_EMAIL,
  ORG_REVOKE_TOKEN,
  ORG_WEB_APP_URL,
  orgNoticeCommand,
} from '../../../test/support/commands';
import {
  ORGANIZATION_NOTICE_TYPES,
  ORGANIZATION_RECIPIENT_KINDS,
  type OrganizationAuthorityNoticeRequestedCommand,
} from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { NotificationSender } from '../notification-sender';
import {
  NotifyOrganizationAuthorityNoticeUseCase,
  organizationAuthorityNoticeBody,
} from './notify-organization-authority-notice.use-case';

const REVOKE_LINK = `${ORG_WEB_APP_URL}/representative-request?noticeToken=${ORG_REVOKE_TOKEN}`;

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyOrganizationAuthorityNoticeUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
    ORG_WEB_APP_URL,
  );
  return { logs, email, useCase };
}

const notice = (
  patch: Partial<OrganizationAuthorityNoticeRequestedCommand> = {},
): OrganizationAuthorityNoticeRequestedCommand => ({
  ...orgNoticeCommand(),
  ...patch,
});

const body = (
  patch: Partial<OrganizationAuthorityNoticeRequestedCommand> = {},
) => organizationAuthorityNoticeBody(notice(patch), ORG_WEB_APP_URL);

describe('NotifyOrganizationAuthorityNoticeUseCase', () => {
  it('emails the contact of the command, with no user id: a legal representative may have no account', async () => {
    const { email, logs, useCase } = setup();
    const command = notice();

    await useCase.execute(command);

    expect(email.sent.map((m) => m.to)).toEqual([ORG_REPRESENTATIVE_EMAIL]);
    expect(email.sent[0].subject).toBe(
      '[AgriContract] Một thành viên của tổ chức vừa được cấp quyền',
    );
    expect(email.sent[0].body).toBe(body());
    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: ORG_REPRESENTATIVE_EMAIL,
        notificationType: 'ORGANIZATION_AUTHORITY_GRANTED',
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      eventType: 'notification.organization_authority_notice_requested',
      templateVersion: 'org-authority-granted/v1',
      recipientUserId: null,
    });
  });

  it.each([
    [
      'AUTHORITY_GRANTED',
      'ORGANIZATION_AUTHORITY_GRANTED',
      'org-authority-granted/v1',
      'Một thành viên của tổ chức vừa được cấp quyền',
    ],
    [
      'AUTHORIZATION_EXPIRING_7_DAYS',
      'ORGANIZATION_AUTHORIZATION_EXPIRING_7_DAYS',
      'org-authorization-expiring-7-days/v1',
      'Giấy ủy quyền sẽ hết hạn sau 7 ngày',
    ],
    [
      'AUTHORIZATION_EXPIRING_2_DAYS',
      'ORGANIZATION_AUTHORIZATION_EXPIRING_2_DAYS',
      'org-authorization-expiring-2-days/v1',
      'Giấy ủy quyền sẽ hết hạn sau 2 ngày',
    ],
    [
      'AUTHORIZATION_EXPIRED',
      'ORGANIZATION_AUTHORIZATION_EXPIRED',
      'org-authorization-expired/v1',
      'Giấy ủy quyền đã hết hạn',
    ],
    [
      'CONTRACT_SIGNED_ON_BEHALF',
      'ORGANIZATION_CONTRACT_SIGNED_ON_BEHALF',
      'org-contract-signed-on-behalf/v1',
      'Hợp đồng được ký nhân danh tổ chức',
    ],
    [
      'NO_SIGNER_LEFT',
      'ORGANIZATION_NO_SIGNER_LEFT',
      'org-no-signer-left/v1',
      'Tổ chức không còn người có quyền ký',
    ],
    [
      'MEMBER_REMOVED',
      'ORGANIZATION_MEMBER_REMOVED',
      'org-member-removed/v1',
      'Một thành viên đã bị gỡ khỏi tổ chức',
    ],
  ] as const)(
    '%s is its own kind, template version and subject',
    async (noticeType, notificationType, templateVersion, subject) => {
      const { email, logs, useCase } = setup();
      const command = notice({ noticeType });

      await useCase.execute(command);

      expect(email.sent[0].subject).toBe(`[AgriContract] ${subject}`);
      expect(
        logs.get({
          eventId: command.eventId,
          recipientEmail: ORG_REPRESENTATIVE_EMAIL,
          notificationType,
        }),
      ).toMatchObject({ templateVersion, status: NotificationStatus.SENT });
    },
  );

  it('a duplicate eventId sends once; a failure rethrows and the redelivery sends it', async () => {
    const { email, useCase } = setup();
    email.failFor.add(ORG_REPRESENTATIVE_EMAIL);

    await expect(useCase.execute(notice())).rejects.toThrow();
    expect(email.sent).toHaveLength(0);

    email.failFor.clear();
    await useCase.execute(notice());
    await useCase.execute(notice());
    expect(email.sent).toHaveLength(1);
  });
});

describe('organizationAuthorityNoticeBody (org-*/v1)', () => {
  it('tells the legal representative who got which authority, until when, and how to revoke it', () => {
    expect(body()).toBe(
      [
        'Một thành viên của tổ chức vừa được cấp quyền trên AgriContract theo',
        'giấy ủy quyền đã được duyệt.',
        '',
        'Tổ chức:',
        `  ${ORG_NAME}`,
        'Thành viên:',
        `  ${ORG_MEMBER_NAME}`,
        'Quyền: ký, giao dịch',
        'Hiệu lực đến:',
        '03/12/2027 00:00:00 (giờ Việt Nam)',
        '',
        'Từ bây giờ, thành viên này dùng được các quyền trên nhân danh tổ chức,',
        'cho đến khi giấy ủy quyền hết hạn hoặc bị thu hồi.',
        '',
        'Bạn nhận thư này vì bạn là người đại diện theo pháp luật của tổ chức',
        'trên hồ sơ AgriContract.',
        'Nếu bạn không ủy quyền cho thành viên này, hoặc muốn thu hồi quyền,',
        'hãy báo ngay tại (Không phải tôi ủy quyền / Thu hồi ngay):',
        REVOKE_LINK,
        '',
      ].join('\n'),
    );
  });

  it.each([
    'AUTHORITY_GRANTED',
    'AUTHORIZATION_EXPIRING_7_DAYS',
    'AUTHORIZATION_EXPIRING_2_DAYS',
    'CONTRACT_SIGNED_ON_BEHALF',
  ] as const)(
    'gives the legal representative the revoke link on %s, an authority still in force',
    (noticeType) => {
      expect(body({ noticeType })).toContain(`\n${REVOKE_LINK}\n`);
    },
  );

  it.each([
    'AUTHORIZATION_EXPIRED',
    'NO_SIGNER_LEFT',
    'MEMBER_REMOVED',
  ] as const)(
    'offers no revoke link on %s: there is no authority left to revoke',
    (noticeType) => {
      const text = body({ noticeType });

      expect(text).not.toContain('representative-request');
      expect(text).toContain('người đại diện theo pháp luật của tổ chức');
    },
  );

  it('links the public form without a token when user-service sent none', () => {
    for (const revokeLinkToken of [null, ' ']) {
      expect(body({ revokeLinkToken })).toContain(
        `\n${ORG_WEB_APP_URL}/representative-request\n`,
      );
    }
  });

  it('encodes the token in the link', () => {
    expect(body({ revokeLinkToken: 'a b&c' })).toContain(
      '/representative-request?noticeToken=a%20b%26c\n',
    );
  });

  it.each(['MEMBER', 'ADMINISTRATOR'] as const)(
    'points %s to the organisation page instead of the revoke link',
    (recipientKind) => {
      const text = body({ recipientKind });

      expect(text).not.toContain('representative-request');
      expect(text).not.toContain('người đại diện theo pháp luật');
      expect(text).toContain(
        `Xem chi tiết trong trang tổ chức trên AgriContract:\n${ORG_WEB_APP_URL}\n`,
      );
    },
  );

  it('says the authorization ran out on AUTHORIZATION_EXPIRED, and that past acts still bind', () => {
    const text = body({ noticeType: 'AUTHORIZATION_EXPIRED' });

    expect(text).toContain(
      'Hết hạn lúc:\n03/12/2027 00:00:00 (giờ Việt Nam)\n',
    );
    expect(text).toContain('làm khi còn quyền vẫn ràng buộc tổ chức.');
  });

  it('names the contract signed on behalf of the organisation', () => {
    const contractId = '1f2e3d4c-5b6a-4978-8695-a4b3c2d1e0f9';

    expect(
      body({ noticeType: 'CONTRACT_SIGNED_ON_BEHALF', contractId }),
    ).toContain(`\nHợp đồng: ${contractId}\n`);
  });

  it('counts the signing tasks waiting when nobody can sign, and says the deadlines still run', () => {
    const text = body({
      noticeType: 'NO_SIGNER_LEFT',
      memberName: null,
      permissions: [],
      expiresAt: null,
      pendingSigningTasks: 3,
    });

    expect(text).toContain('\nViệc đang chờ ký: 3\n');
    expect(text).toContain('không dừng lại vì tổ chức không còn người ký.');
    expect(text).not.toContain('Thành viên:');
    expect(text).not.toContain('Quyền:');
    expect(text).not.toContain('Hiệu lực đến:');
  });

  it('shows pending signing tasks on NO_SIGNER_LEFT only', () => {
    expect(body({ pendingSigningTasks: 3 })).not.toContain('Việc đang chờ ký');
  });

  it('names each permission once, in the order sent', () => {
    expect(
      body({ permissions: ['ADMINISTER', 'TRADE', 'ADMINISTER', 'SIGN'] }),
    ).toContain('\nQuyền: quản trị, giao dịch, ký\n');
  });

  it('says a blank organisation or member name is missing rather than leaving it empty', () => {
    const text = body({ organizationName: ' ', memberName: '' });

    expect(text).toContain(
      'Tổ chức:\n  (chưa có tên)\nThành viên:\n  (chưa có tên)\n',
    );
  });

  it('converts an instant sent with an offset', () => {
    expect(body({ expiresAt: '2027-12-03T00:00:00+07:00' })).toContain(
      '03/12/2027 00:00:00 (giờ Việt Nam)',
    );
  });

  it('keeps every line within 76 characters but the link, for every notice and recipient', () => {
    const longName =
      'Công ty Trách nhiệm hữu hạn Một thành viên Xuất nhập khẩu Cà phê Tây Nguyên Đắk Lắk';
    for (const noticeType of ORGANIZATION_NOTICE_TYPES) {
      for (const recipientKind of ORGANIZATION_RECIPIENT_KINDS) {
        const text = body({
          noticeType: noticeType,
          recipientKind,
          organizationName: longName,
          memberName: longName,
          permissions: ['TRADE', 'SIGN', 'ADMINISTER'],
          contractId: '1f2e3d4c-5b6a-4978-8695-a4b3c2d1e0f9',
          pendingSigningTasks: 12,
        });
        for (const line of text.split('\n')) {
          if (line.startsWith(ORG_WEB_APP_URL)) continue;
          expect(line.length).toBeLessThanOrEqual(76);
        }
      }
    }
  });
});
