import { APPROVAL_QUEUES } from './dead-letter.intake';
import { STAFF_ACCOUNT_QUEUE, queueName, routingKeys } from './topology';

/** Money, breach and reputation events of data-governance design §8b.1. */
const RULE =
  /^(contract\.terminated|(remedy|breach|bank|escrow)\..+|reputation\.(un)?locked)$/;

it('needs an ADMIN for exactly the queues of data-governance design §8b.1', () => {
  expect(APPROVAL_QUEUES).toEqual([
    ...routingKeys()
      .filter((key) => RULE.test(key))
      .map(queueName),
    STAFF_ACCOUNT_QUEUE,
  ]);
  expect(APPROVAL_QUEUES).toEqual([
    'conversation-svc.contract.terminated',
    'conversation-svc.user.staff_account_changed',
  ]);
});
