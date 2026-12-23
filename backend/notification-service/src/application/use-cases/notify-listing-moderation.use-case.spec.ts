import {
  FakeEmailPort,
  InMemoryNotificationLogRepository,
} from '../../../test/support/fakes';
import {
  LISTING_PRODUCT_NAME,
  LISTING_REASON,
  LISTING_SELLER_EMAIL,
  LISTING_SELLER_ID,
  listingModerationCommand,
} from '../../../test/support/commands';
import type { ListingModerationRequestedCommand } from '../commands';
import { NotificationStatus } from '../../domain/notification-log';
import { COMMAND_KINDS } from '../notification-command-kinds';
import { NotificationSender } from '../notification-sender';
import {
  NotifyListingModerationUseCase,
  listingModerationRequestedBody,
  listingModerationRequestedSubject,
} from './notify-listing-moderation.use-case';

const KIND = COMMAND_KINDS.listingModeration;

function setup() {
  const logs = new InMemoryNotificationLogRepository();
  const email = new FakeEmailPort();
  const useCase = new NotifyListingModerationUseCase(
    new NotificationSender(logs, email, {
      logger: { error: () => undefined },
    }),
  );
  return { logs, email, useCase };
}

const unsuspended = (): ListingModerationRequestedCommand => ({
  ...listingModerationCommand(),
  action: 'UNSUSPENDED',
  reason: 'Bên bán đã tải lên giấy chứng nhận đúng.',
});

describe('NotifyListingModerationUseCase', () => {
  it('emails the seller at the address of the command', async () => {
    const { email, useCase } = setup();

    await useCase.execute(listingModerationCommand());

    expect(email.sent).toEqual([
      expect.objectContaining({
        to: LISTING_SELLER_EMAIL,
        subject: `[AgriContract] Tin đăng "${LISTING_PRODUCT_NAME}" đang bị tạm ngưng`,
        body: listingModerationRequestedBody(listingModerationCommand()),
      }),
    ]);
  });

  it('records the row with its type, template version and the seller id', async () => {
    const { logs, useCase } = setup();
    const command = listingModerationCommand();

    await useCase.execute(command);

    expect(
      logs.get({
        eventId: command.eventId,
        recipientEmail: LISTING_SELLER_EMAIL,
        notificationType: KIND.notificationType,
      }),
    ).toMatchObject({
      status: NotificationStatus.SENT,
      eventType: 'notification.listing_moderation_requested',
      notificationType: 'LISTING_MODERATION',
      templateVersion: 'listing-moderation/v1',
      recipientUserId: LISTING_SELLER_ID,
    });
  });

  it('a duplicate eventId sends once', async () => {
    const { email, useCase } = setup();

    await useCase.execute(listingModerationCommand());
    await useCase.execute(listingModerationCommand());

    expect(email.sent).toHaveLength(1);
  });

  it('a suspension and then an unsuspension are two commands, and two emails', async () => {
    const { email, useCase } = setup();

    await useCase.execute(listingModerationCommand());
    await useCase.execute({
      ...unsuspended(),
      eventId: '0e1f2a3b-4c5d-4e6f-8a7b-8c9d0e1f2a3b',
    });

    expect(email.sent.map((m) => m.subject)).toEqual([
      `[AgriContract] Tin đăng "${LISTING_PRODUCT_NAME}" đang bị tạm ngưng`,
      `[AgriContract] Tin đăng "${LISTING_PRODUCT_NAME}" đã được bỏ tạm ngưng`,
    ]);
  });

  it('a failure rethrows and the redelivery sends it', async () => {
    const { email, useCase } = setup();
    email.failFor.add(LISTING_SELLER_EMAIL);

    await expect(useCase.execute(listingModerationCommand())).rejects.toThrow();
    expect(email.sent).toHaveLength(0);

    email.failFor.clear();
    await useCase.execute(listingModerationCommand());
    expect(email.sent).toHaveLength(1);
  });
});

describe('listingModerationRequestedBody (listing-moderation/v1)', () => {
  it('SUSPENDED: the listing, the reason, what the suspension stops and keeps, and when', () => {
    expect(listingModerationRequestedBody(listingModerationCommand())).toBe(
      [
        'Nhân viên vận hành AgriContract đã tạm ngưng một tin đăng của bạn.',
        '',
        'Tin đăng:',
        `  ${LISTING_PRODUCT_NAME}`,
        '',
        'Lý do của nhân viên vận hành:',
        `  ${LISTING_REASON}`,
        '',
        'Trong thời gian tạm ngưng:',
        '  - Tin đăng bị ẩn khỏi sàn: người mua không tìm thấy và không xem được.',
        '  - Không ai gửi được đề nghị mới cho tin đăng này.',
        '  - Các đề nghị và hợp đồng đã giữ hàng vẫn tiếp tục như bình thường.',
        '  - Bạn chưa sửa, đóng hay mở bán lại được tin đăng.',
        'Bạn xem trạng thái và lý do tại trang của tin đăng trên AgriContract.',
        '',
        'Thời điểm tạm ngưng:',
        '20/12/2026 09:30:00 (giờ Việt Nam)',
        '',
      ].join('\n'),
    );
  });

  it('UNSUSPENDED: the listing is back as it was, with the reason too', () => {
    expect(listingModerationRequestedBody(unsuspended())).toBe(
      [
        'Nhân viên vận hành AgriContract đã bỏ tạm ngưng một tin đăng của bạn.',
        '',
        'Tin đăng:',
        `  ${LISTING_PRODUCT_NAME}`,
        '',
        'Lý do của nhân viên vận hành:',
        '  Bên bán đã tải lên giấy chứng nhận đúng.',
        '',
        'Tin đăng trở về đúng trạng thái như trước khi bị tạm ngưng.',
        'Bạn xem trạng thái tại trang của tin đăng trên AgriContract.',
        '',
        'Thời điểm bỏ tạm ngưng:',
        '20/12/2026 09:30:00 (giờ Việt Nam)',
        '',
      ].join('\n'),
    );
  });

  it('shows the reason as plain text: markup is quoted as typed, never rendered', () => {
    const reason = '<b>Vi phạm</b> <a href="https://evil.test">xem</a> &amp;';
    const body = listingModerationRequestedBody({
      ...listingModerationCommand(),
      reason,
    });

    // Mails are text/plain only (EmailMessage has no HTML part): the staff
    // text reaches the seller character for character, as text.
    expect(body).toContain(`  ${reason}`);
  });

  it('wraps a long reason to 72 columns under its heading', () => {
    const body = listingModerationRequestedBody({
      ...listingModerationCommand(),
      reason: 'lý do '.repeat(80).trim(),
    });
    const reasonLines = body
      .split('Lý do của nhân viên vận hành:\n')[1]
      .split('\n\n')[0]
      .split('\n');

    expect(reasonLines.length).toBeGreaterThan(1);
    for (const line of reasonLines) {
      expect(line.length).toBeLessThanOrEqual(74);
      expect(line.startsWith('  ')).toBe(true);
    }
  });

  it('keeps every fixed line within 76 characters', () => {
    for (const command of [listingModerationCommand(), unsuspended()]) {
      for (const line of listingModerationRequestedBody(command).split('\n')) {
        expect(line.length).toBeLessThanOrEqual(76);
      }
    }
  });
});

describe('listingModerationRequestedSubject', () => {
  it('a blank product name, which the contract allows, gets a label in the subject and the body', () => {
    const command = { ...listingModerationCommand(), productName: '  ' };

    expect(listingModerationRequestedSubject(command)).toBe(
      '[AgriContract] Tin đăng "(sản phẩm chưa có tên)" đang bị tạm ngưng',
    );
    expect(listingModerationRequestedBody(command)).toContain(
      'Tin đăng:\n  (sản phẩm chưa có tên)\n',
    );
  });

  it('keeps a product name with line breaks on one line', () => {
    expect(
      listingModerationRequestedSubject({
        ...listingModerationCommand(),
        productName: 'Cà phê\r\nBcc: someone@evil.test',
      }),
    ).toBe(
      '[AgriContract] Tin đăng "Cà phê Bcc: someone@evil.test" đang bị tạm ngưng',
    );
  });
});
