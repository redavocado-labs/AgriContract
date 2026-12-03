import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  ORG_INVITEE_EMAIL,
  ORG_NAME,
  ORG_WEB_APP_URL,
  orgInvitationCommand,
} from '../../../test/support/commands';
import type { OrganizationInvitationRequestedCommand } from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { NotificationSender } from '../notification-sender';
import {
  NotifyOrganizationInvitationUseCase,
  organizationInvitationBody,
} from './notify-organization-invitation.use-case';

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyOrganizationInvitationUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
    ORG_WEB_APP_URL,
  );
  return { logs, email, useCase };
}

const body = (patch: Partial<OrganizationInvitationRequestedCommand> = {}) =>
  organizationInvitationBody(
    { ...orgInvitationCommand(), ...patch },
    ORG_WEB_APP_URL,
  );

describe('NotifyOrganizationInvitationUseCase', () => {
  it('emails the invited address and records the row, with no user id', async () => {
    const { email, logs, useCase } = setup();
    const command = orgInvitationCommand();

    await useCase.execute(command);

    expect(email.sent.map((m) => m.to)).toEqual([ORG_INVITEE_EMAIL]);
    expect(email.sent[0].subject).toBe(
      '[AgriContract] Lời mời tham gia tổ chức',
    );
    expect(email.sent[0].body).toBe(body());
    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: ORG_INVITEE_EMAIL,
        notificationType: 'ORGANIZATION_INVITATION',
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      eventType: 'notification.organization_invitation_requested',
      templateVersion: 'org-invitation/v1',
      recipientUserId: null,
    });
  });

  it('a duplicate eventId sends once; a failure rethrows and the redelivery sends it', async () => {
    const { email, useCase } = setup();
    email.failFor.add(ORG_INVITEE_EMAIL);

    await expect(useCase.execute(orgInvitationCommand())).rejects.toThrow();
    expect(email.sent).toHaveLength(0);

    email.failFor.clear();
    await useCase.execute(orgInvitationCommand());
    await useCase.execute(orgInvitationCommand());
    expect(email.sent).toHaveLength(1);
  });
});

describe('organizationInvitationBody (org-invitation/v1)', () => {
  it('names the organisation, the permissions, the deadline and how to accept', () => {
    expect(body()).toBe(
      [
        'Bạn được mời tham gia tổ chức sau trên AgriContract:',
        '',
        `  ${ORG_NAME}`,
        '',
        'Quyền được mời: giao dịch',
        'Lời mời hết hạn lúc:',
        '10/12/2026 09:00:00 (giờ Việt Nam)',
        '',
        'Để chấp nhận, hãy đăng nhập AgriContract bằng chính địa chỉ email này',
        '(hoặc đăng ký nếu bạn chưa có tài khoản), rồi mở lời mời:',
        ORG_WEB_APP_URL,
        'Bạn không cần nhập lại mã số thuế hay giấy tờ của tổ chức. Lời mời',
        'không bao giờ cấp quyền ký hợp đồng: quyền ký chỉ có qua giấy ủy quyền',
        'được duyệt.',
        '',
        'Nếu bạn không biết tổ chức này, hãy bỏ qua email: không có gì thay đổi',
        'nếu bạn không chấp nhận.',
        '',
      ].join('\n'),
    );
  });

  it('names each permission once, in the order sent', () => {
    expect(
      body({ permissions: ['ADMINISTER', 'TRADE', 'ADMINISTER'] }),
    ).toContain('\nQuyền được mời: quản trị, giao dịch\n');
  });

  it('says an invitation with no permission lets the member view only', () => {
    expect(body({ permissions: [] })).toContain(
      '\nQuyền được mời: chỉ xem dữ liệu của tổ chức\n',
    );
  });

  it('wraps a long organisation name, and says a blank one is missing', () => {
    const long = body({
      organizationName:
        'Công ty Trách nhiệm hữu hạn Một thành viên Xuất nhập khẩu Cà phê Tây Nguyên Đắk Lắk',
    });
    for (const line of long.split('\n')) {
      expect(line.length).toBeLessThanOrEqual(76);
    }
    expect(body({ organizationName: '  ' })).toContain('\n  (chưa có tên)\n');
  });

  it('converts an instant sent with an offset', () => {
    expect(body({ expiresAt: '2026-12-10T09:00:00+07:00' })).toContain(
      '10/12/2026 09:00:00 (giờ Việt Nam)',
    );
  });
});
