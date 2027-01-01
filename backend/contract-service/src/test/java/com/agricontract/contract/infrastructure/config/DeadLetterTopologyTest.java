package com.agricontract.contract.infrastructure.config;

import com.agricontract.eventing.deadletter.DeadLetterQueues;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** DLQ replay (#258) against the queues contract-service declares: none may be missing or lose a message. */
class DeadLetterTopologyTest {

    private static final String DLX = "agricontract.escrow.dlx";

    private final RabbitMQConfig config = new RabbitMQConfig();
    private final Declarables declared = config.contractDeclarables();
    private final DeadLetterQueues deadLetters = config.deadLetterQueues();

    @Test
    void everyConsumerQueue_isCovered() {
        List<String> consumed = declared.getDeclarablesByType(Queue.class).stream()
                .map(Queue::getName).filter(name -> !name.endsWith(".dlq")).toList();

        assertThat(deadLetters.queues()).containsExactlyInAnyOrderElementsOf(consumed);
    }

    /** The original routing key reaches the .dlq, and so does the queue's own name, which a replay carries. */
    @Test
    void aReplayedMessageThatFailsAgain_reachesTheSameDlq() {
        for (String queue : deadLetters.queues()) {
            List<String> keys = declared.getDeclarablesByType(Binding.class).stream()
                    .filter(binding -> binding.getExchange().equals(DLX)
                            && binding.getDestination().equals(queue + ".dlq"))
                    .map(Binding::getRoutingKey).toList();
            assertThat(keys).as(queue).contains(queue).hasSize(2);
        }
    }

    /** Everything but the three queues that move no money and settle no delivery (governance design 8b.1). */
    @Test
    void theMoneyEvidenceAndStaffQueues_needAnAdmin() {
        List<String> ordinary = deadLetters.queues().stream()
                .filter(queue -> !deadLetters.approvalQueues().contains(queue)).toList();

        assertThat(ordinary).containsExactlyInAnyOrder("contract-svc.file.ready", "contract-svc.file.failed",
                "contract-svc.inspection.level1_5_assigned");
    }
}
