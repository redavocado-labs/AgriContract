package com.agricontract.bank.infrastructure.config;

import com.agricontract.bank.infrastructure.messaging.OutboxReconciliationAlertPublisher;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * Durable queues for bank events whose consumers may start later or have yet to be implemented.
 *
 * <p>The outbox poller publishes with mandatory=true and stops its whole batch on an event no queue receives (D23):
 * an unbound bank.release_completed would block every later result, the bank.lock_completed of other contracts
 * included. Declared exactly as escrow-service declares its bank.lock_* queues (queue {@code escrow-svc.<routingKey>},
 * DLX {@code agricontract.contracts.dlx}), so escrow's own declaration later is a no-op and the results kept here are
 * consumed then. Remove once escrow-service declares them. DlqMonitor watches bank's own DLQs only
 * (RabbitConfiguration.DLQS), not these.
 */
@Configuration
public class ConsumerQueuesDeclaredAhead {

    static final String ESCROW_DLX = "agricontract.contracts.dlx";
    static final List<String> RESULT_KEYS = List.of(
            "bank.release_completed", "bank.release_failed", "bank.refund_completed", "bank.refund_failed",
            "bank.seize_completed", "bank.seize_failed");

    /**
     * notification-service's bank row (topology.ts): queue {@code notification-svc.<key>}, DLX
     * notification-svc.bank.dlx, byte for byte, so a queued alert cannot stall bank results while notification is
     * offline. The security keys are published by GenesisVerifierKey on first start and by an emergency lock (#986).
     */
    static final List<String> NOTIFICATION_KEYS = List.of(
            OutboxReconciliationAlertPublisher.EVENT_TYPE,
            "notification.verifier_key_anchor_requested",
            "notification.security_lock_changed_requested");
    /** audit-service's catalog queues (CatalogEvent.queue: audit-svc.<eventType>, agricontract.audit.dlx). */
    static final List<String> AUDIT_KEYS = List.of(
            "bank.large_transaction_flagged", "bank.suspicious_report_created",
            "bank.verifier_key_registered", "bank.security_lock_changed");

    @Bean
    Declarables notificationQueuesDeclaredAhead() {
        TopicExchange bank = new TopicExchange(RabbitConfiguration.BANK_EXCHANGE, true, false);
        List<Declarable> declarables = new ArrayList<>(List.of(bank));
        addQueues(declarables, bank, "notification-svc.", "notification-svc.bank.dlx", NOTIFICATION_KEYS);
        return new Declarables(declarables);
    }

    @Bean
    Declarables bankEventQueuesDeclaredAhead() {
        TopicExchange bank = new TopicExchange(RabbitConfiguration.BANK_EXCHANGE, true, false);
        List<Declarable> declarables = new ArrayList<>(List.of(bank));
        addQueues(declarables, bank, "escrow-svc.", ESCROW_DLX, RESULT_KEYS);
        addQueues(declarables, bank, "audit-svc.", "agricontract.audit.dlx", AUDIT_KEYS);
        addQueues(declarables, bank, "reputation-svc.", "agricontract.reputation.dlx",
                List.of("bank.large_transaction_flagged"));
        return new Declarables(declarables);
    }

    private static void addQueues(List<Declarable> declarables, TopicExchange bank,
                                  String queuePrefix, String dlxName, List<String> keys) {
        DirectExchange dlx = new DirectExchange(dlxName, true, false);
        declarables.add(dlx);
        for (String key : keys) {
            Queue queue = QueueBuilder.durable(queuePrefix + key).deadLetterExchange(dlxName).build();
            Queue dlq = QueueBuilder.durable(queue.getName() + ".dlq").build();
            Binding binding = BindingBuilder.bind(queue).to(bank).with(key);
            Binding dlqBinding = BindingBuilder.bind(dlq).to(dlx).with(key);
            declarables.addAll(List.of(queue, dlq, binding, dlqBinding));
        }
    }
}
