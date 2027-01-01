package com.agricontract.reputation.infrastructure.config;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.*;
import static org.assertj.core.api.Assertions.*;
class RabbitTopologyTest {
    @Test void approvalRulesCoverEveryDeclaredReputationConsumer() {
        var policy = new RabbitConfiguration().deadLetterQueues();
        assertThat(policy.queues()).containsExactlyInAnyOrder("reputation-svc.contract.settled",
                "reputation-svc.milestone.dispute_resolved", "reputation-svc.remedy.finalized",
                RabbitConfiguration.STRUCTURING_QUEUE, RabbitConfiguration.STAFF_QUEUE);
        assertThat(policy.approvalQueues()).containsExactlyInAnyOrder("reputation-svc.remedy.finalized",
                RabbitConfiguration.STRUCTURING_QUEUE, RabbitConfiguration.STAFF_QUEUE);

    }
    @Test void ownsDlxAndPreservesCanonicalDeadLetterKeys() {
        var topology = new RabbitConfiguration().reputationBindings();
        assertThat(topology.getDeclarablesByType(DirectExchange.class)).singleElement()
                .satisfies(exchange -> {
                    assertThat(exchange.getName()).isEqualTo("agricontract.reputation.dlx");
                    assertThat(exchange.isDurable()).isTrue();
                });
        for (String key : RabbitConfiguration.EVENT_KEYS) {
            String queueName = "reputation-svc." + key;
            assertThat(topology.getDeclarablesByType(Queue.class)).filteredOn(q -> q.getName().equals(queueName))
                    .singleElement().satisfies(queue -> {
                        assertThat(queue.getArguments()).containsEntry("x-dead-letter-exchange", "agricontract.reputation.dlx")
                                .doesNotContainKey("x-dead-letter-routing-key");
                    });
            assertThat(topology.getDeclarablesByType(Binding.class))
                    .filteredOn(binding -> binding.getDestination().equals(queueName)).singleElement()
                    .satisfies(binding -> {
                        assertThat(binding.getExchange()).isEqualTo(key.equals(RabbitConfiguration.STRUCTURING_DETECTED)
                                ? "agricontract.analytics" : "agricontract.contracts");
                        assertThat(binding.getRoutingKey()).isEqualTo(key);
                    });
            assertThat(topology.getDeclarablesByType(Binding.class))
                    .filteredOn(binding -> binding.getDestination().equals(queueName + ".dlq"))
                    .allSatisfy(binding -> assertThat(binding.getExchange()).isEqualTo("agricontract.reputation.dlx"))
                    .extracting(Binding::getRoutingKey).containsExactlyInAnyOrder(key, queueName);
        }
        assertThat(topology.getDeclarablesByType(Queue.class)).filteredOn(q -> q.getName().equals(RabbitConfiguration.STAFF_QUEUE))
                .singleElement().satisfies(q -> assertThat(q.getArguments()).containsEntry("x-dead-letter-exchange", "agricontract.reputation.dlx"));
        assertThat(topology.getDeclarablesByType(Binding.class)).filteredOn(b -> b.getDestination().equals(RabbitConfiguration.STAFF_QUEUE))
                .singleElement().satisfies(b -> assertThat(b.getExchange()).isEqualTo("agricontract.user"));
        assertThat(topology.getDeclarablesByType(Binding.class)).filteredOn(b -> b.getDestination().equals(RabbitConfiguration.STAFF_QUEUE + ".dlq"))
                .allSatisfy(b -> assertThat(b.getExchange()).isEqualTo("agricontract.reputation.dlx"))
                .extracting(Binding::getRoutingKey)
                .containsExactlyInAnyOrder(RabbitConfiguration.STAFF_CHANGED, RabbitConfiguration.STAFF_QUEUE);
    }
    @Test void declaredAheadGovernanceQueueMatchesAuditCatalogConventions() {
        var topology = new ConsumerQueuesDeclaredAhead().auditGovernanceQueueDeclaredAhead();
        assertThat(topology.getDeclarablesByType(Queue.class)).hasSize(2);
        assertThat(topology.getDeclarablesByType(Queue.class)).allSatisfy(q -> {
            assertThat(q.isDurable()).isTrue();
            assertThat(q.isAutoDelete()).isFalse();
            assertThat(q.isExclusive()).isFalse();
            assertThat(q.getArguments()).isEqualTo(q.getName().endsWith(".dlq") ? java.util.Map.of()
                    : java.util.Map.of("x-dead-letter-exchange", "agricontract.audit.dlx"));
        });
        assertThat(topology.getDeclarablesByType(Binding.class)).hasSize(2).allSatisfy(b -> {
            assertThat(b.getRoutingKey()).isEqualTo("reputation.governance_action_recorded");
            assertThat(b.getDestination()).isEqualTo(b.getExchange().equals("agricontract.audit.dlx")
                    ? "audit-svc.reputation.governance_action_recorded.dlq" : "audit-svc.reputation.governance_action_recorded");
        });
        assertThat(RabbitConfiguration.DLQS).noneMatch(q -> q.startsWith("audit-svc."));
    }
}
