package com.agricontract.bank.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;

/**
 * #986: every key bank-service publishes with mandatory=true has a queue before its consumer has started, with the
 * consumer's own name and DLX, or the outbox poller stalls on the first unroutable row.
 */
class ConsumerQueuesDeclaredAheadTest {
    private final ConsumerQueuesDeclaredAhead config = new ConsumerQueuesDeclaredAhead();
    private final List<Declarables> all = List.of(config.notificationQueuesDeclaredAhead(),
            config.bankEventQueuesDeclaredAhead());

    @ParameterizedTest
    @CsvSource({
            "notification.verifier_key_anchor_requested, notification-svc., notification-svc.bank.dlx",
            "notification.security_lock_changed_requested, notification-svc., notification-svc.bank.dlx",
            "notification.reconciliation_mismatch_requested, notification-svc., notification-svc.bank.dlx",
            "bank.verifier_key_registered, audit-svc., agricontract.audit.dlx",
            "bank.security_lock_changed, audit-svc., agricontract.audit.dlx"
    })
    void securityAndAlertKeysHaveTheConsumersQueue(String key, String prefix, String dlx) {
        Queue queue = queue(prefix + key);
        assertThat(queue.isDurable()).isTrue();
        assertThat(queue.getArguments()).containsExactlyEntriesOf(java.util.Map.of("x-dead-letter-exchange", dlx));
        assertThat(queue(prefix + key + ".dlq").getArguments()).isEmpty();
        assertThat(bindings()).anySatisfy(b -> {
            assertThat(b.getDestination()).isEqualTo(prefix + key);
            assertThat(b.getExchange()).isEqualTo(RabbitConfiguration.BANK_EXCHANGE);
            assertThat(b.getRoutingKey()).isEqualTo(key);
        });
        assertThat(bindings()).anySatisfy(b -> {
            assertThat(b.getDestination()).isEqualTo(prefix + key + ".dlq");
            assertThat(b.getExchange()).isEqualTo(dlx);
            assertThat(b.getRoutingKey()).isEqualTo(key);
        });
    }

    /** D163: reputation-service does not consume bank.large_transaction_flagged in Phase 2; audit-service does. */
    @Test
    void largeTransactionFlagged_goesToAuditOnly() {
        assertThat(queue("audit-svc.bank.large_transaction_flagged").getArguments())
                .containsEntry("x-dead-letter-exchange", "agricontract.audit.dlx");
        assertThat(declared(Queue.class).map(Queue::getName)).noneMatch(name -> name.startsWith("reputation-svc."));
    }

    @Test
    void noQueueIsDeclaredTwice() {
        List<String> names = declared(Queue.class).map(Queue::getName).toList();
        assertThat(names).doesNotHaveDuplicates();
    }

    private Queue queue(String name) {
        return declared(Queue.class).filter(q -> q.getName().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError("no queue " + name));
    }

    private List<Binding> bindings() {
        return declared(Binding.class).toList();
    }

    private <T> Stream<T> declared(Class<T> type) {
        return all.stream().flatMap(d -> d.getDeclarablesByType(type).stream());
    }
}
