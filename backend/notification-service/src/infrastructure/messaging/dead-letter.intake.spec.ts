import type { Channel } from 'amqplib';
import type { Pool } from 'mysql2/promise';
import type { AmqpService } from './amqp.provider';
import { APPROVAL_QUEUES, DeadLetterIntake } from './dead-letter.intake';
import { consumedQueues, dlqNames } from './topology';

describe('DeadLetterIntake', () => {
  it('needs an ADMIN for exactly the queues of data-governance design §8b.1', () => {
    expect([...APPROVAL_QUEUES].sort()).toEqual([
      'notification-svc.notification.audit_digest_requested',
      'notification-svc.notification.audit_failure_requested',
      'notification-svc.notification.contract_anchor_requested',
      'notification-svc.notification.milestone_anchor_requested',
      'notification-svc.notification.reconciliation_mismatch_requested',
      'notification-svc.notification.security_lock_changed_requested',
      'notification-svc.notification.verifier_key_anchor_requested',
      'notification-svc.user.staff_account_changed',
    ]);
    for (const queue of APPROVAL_QUEUES) {
      expect(consumedQueues()).toContain(queue);
    }
  });

  it('takes the messages of every DLQ and follows staff locks, until shutdown', async () => {
    const consumed: string[] = [];
    const cancel = jest.fn(() => Promise.resolve({}));
    const channel = {
      consume: (queue: string) => {
        consumed.push(queue);
        return Promise.resolve({ consumerTag: queue });
      },
      cancel,
    } as unknown as Channel;
    const intake = new DeadLetterIntake(
      {} as Pool,
      {
        onChannelReady: (attach: (ch: Channel) => Promise<void>) =>
          attach(channel),
      } as unknown as AmqpService,
    );

    await intake.onModuleInit();
    expect(consumed).toEqual([
      ...dlqNames(),
      'notification-svc.user.staff_account_changed',
    ]);

    await intake.beforeApplicationShutdown();
    expect(cancel).toHaveBeenCalledTimes(consumed.length);
  });
});
