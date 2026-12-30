package com.agricontract.user.infrastructure.config;

import com.agricontract.eventing.deadletter.DeadLetterQueues;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** DLQ replay (#1086) against the queues user-service declares: none may be missing from the list or lose a message. */
class DeadLetterTopologyTest {

    private static final String DLX = "agricontract.user.dlx";
    /** Governance design 8b.1: the routing keys that need an ADMIN when this service consumes them. */
    private static final Pattern NEEDS_ADMIN = Pattern.compile("contract\\.terminated|user\\.staff_account_changed"
            + "|reputation\\.(locked|unlocked)|(remedy|breach|bank|escrow)\\..*");

    private final RabbitConfiguration config = new RabbitConfiguration();
    private final List<Declarables> declared =
            Stream.of(config.reputationLockDeclarables(), config.fileScanDeclarables(),
                    config.staffAccountDeclarables(config.userExchange("agricontract.user"))).toList();
    private final DeadLetterQueues deadLetters = config.deadLetterQueues();

    @Test
    void everyConsumerQueue_isCovered() {
        List<String> consumed = declared.stream().flatMap(d -> d.getDeclarablesByType(Queue.class).stream())
                .map(Queue::getName).filter(name -> !name.endsWith(".dlq")).toList();

        assertThat(deadLetters.queues()).containsExactlyInAnyOrderElementsOf(consumed);
    }

    /** Every key of the DLX reaches one queue's .dlq, and so does the queue's own name, which a replay carries. */
    @Test
    void aReplayedMessageThatFailsAgain_reachesTheSameDlq() {
        for (String queue : deadLetters.queues()) {
            assertThat(keysTo(queue + ".dlq")).as(queue).contains(queue).hasSizeGreaterThan(1);
        }
    }

    @Test
    void exactlyTheMoneyAndSecurityQueues_needAnAdmin() {
        List<String> expected = deadLetters.queues().stream()
                .filter(queue -> keysTo(queue + ".dlq").stream().anyMatch(key -> NEEDS_ADMIN.matcher(key).matches()))
                .toList();

        assertThat(deadLetters.approvalQueues()).containsExactlyInAnyOrderElementsOf(expected)
                .containsExactlyInAnyOrder("user-svc.reputation", "user-svc.user.staff_account_changed");
    }

    private List<String> keysTo(String dlq) {
        return declared.stream().flatMap(d -> d.getDeclarablesByType(Binding.class).stream())
                .filter(binding -> binding.getExchange().equals(DLX) && binding.getDestination().equals(dlq))
                .map(Binding::getRoutingKey).toList();
    }
}
