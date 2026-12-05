import { Injectable } from '@nestjs/common';
import {
  AmqpConfirmPublisher,
  type EventPublisher,
  type PublishMessage,
} from '@agricontract/eventing';
import type { ConfirmChannel } from 'amqplib';

/**
 * The outbox poller's publisher: publishes with confirms on the confirm
 * channel of the latest connection. Before the first connection, or on a
 * closed channel, the publish fails and the outbox row simply waits.
 */
@Injectable()
export class ConfirmChannelPublisher implements EventPublisher {
  private channel?: ConfirmChannel;

  /** Called on every (re)connect with the new confirm channel. */
  use(channel: ConfirmChannel): void {
    this.channel = channel;
  }

  publish(message: PublishMessage): Promise<void> {
    const channel = this.channel;
    if (!channel) {
      return Promise.reject(new Error('RabbitMQ is not connected'));
    }
    return new AmqpConfirmPublisher(channel).publish(message);
  }
}
