package com.agricontract.inspection.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;

import static org.assertj.core.api.Assertions.assertThat;

class ReplayDeadLetterTopologyTest {
    @Test
    void approvalPolicyMatchesInspectionKeys() {
        var policy = new AssignmentRabbitConfiguration().deadLetterQueues();
        assertThat(policy.queues()).containsExactlyInAnyOrder(AssignmentRabbitConfiguration.QUEUE,
                AssignmentRabbitConfiguration.STAFF_QUEUE, Level2FileRabbitConfiguration.READY_QUEUE,
                Level2FileRabbitConfiguration.NOTICE_QUEUE);
        assertThat(policy.approvalQueues()).containsExactly(AssignmentRabbitConfiguration.STAFF_QUEUE);

    }
    @Test
    void eachConsumerQueueRoutesReplayFailuresBackToItsOwnDeadLetterQueue() {
        var assignments = new AssignmentRabbitConfiguration().assignmentBindings();
        assertReplayBinding(assignments, AssignmentRabbitConfiguration.QUEUE);
        assertReplayBinding(assignments, AssignmentRabbitConfiguration.STAFF_QUEUE);
        var files = new Level2FileRabbitConfiguration().level2FileQueues();
        assertReplayBinding(files, Level2FileRabbitConfiguration.READY_QUEUE);
        assertReplayBinding(files, Level2FileRabbitConfiguration.NOTICE_QUEUE);
    }

    private static void assertReplayBinding(Declarables declarations, String queue) {
        assertThat(declarations.getDeclarablesByType(Binding.class))
                .filteredOn(binding -> binding.getExchange().equals(AssignmentRabbitConfiguration.DLX)
                        && binding.getDestination().equals(queue + ".dlq")
                        && binding.getRoutingKey().equals(queue))
                .hasSize(1);
    }
}
