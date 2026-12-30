package com.agricontract.inspection.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;

import static org.assertj.core.api.Assertions.assertThat;

class ReplayDeadLetterTopologyTest {
    @Test
    void approvalPolicyMatchesInspectionKeys() {
        var required = java.util.List.of("user.staff_account_changed", "remedy.finalized", "breach.detected",
                "contract.terminated", "bank.paid", "escrow.released");
        for (String key : required) assertThat(com.agricontract.inspection.infrastructure.persistence.DeadLetterOperations.approvalRequired(key)).as(key).isTrue();
        for (String key : java.util.List.of(AssignmentRabbitConfiguration.KEY, AssignmentRabbitConfiguration.LEVEL2_KEY,
                AssignmentRabbitConfiguration.CANCEL_KEY, "file.ready", "file.email_notice", "analytics.structuring_pattern_detected"))
            assertThat(com.agricontract.inspection.infrastructure.persistence.DeadLetterOperations.approvalRequired(key)).as(key).isFalse();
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
