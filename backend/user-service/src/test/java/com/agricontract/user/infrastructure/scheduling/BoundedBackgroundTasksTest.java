package com.agricontract.user.infrastructure.scheduling;

import com.agricontract.eventing.correlation.CorrelationIds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

// D185: a task logs and publishes under the correlationId of the request that submitted it, and leaves none behind.
class BoundedBackgroundTasksTest {

    private final BoundedBackgroundTasks tasks = new BoundedBackgroundTasks();

    @AfterEach
    void stop() throws InterruptedException {
        tasks.stop();
    }

    @Test
    void theTaskRunsUnderTheCallersCorrelationId_andTheThreadsKeepNone() throws Exception {
        String id = UUID.randomUUID().toString();
        // More tasks than threads, so each of the two threads is used again afterwards.
        for (int i = 0; i < 4; i++) {
            try (CorrelationIds.Scope ignored = CorrelationIds.open(id)) {
                assertThat(idSeenByATask()).contains(id);
            }
        }
        for (int i = 0; i < 4; i++) {
            assertThat(idSeenByATask()).isEmpty();
        }
    }

    private Optional<String> idSeenByATask() throws Exception {
        CompletableFuture<Optional<String>> seen = new CompletableFuture<>();
        tasks.submit(() -> seen.complete(CorrelationIds.current()));
        return seen.get(5, TimeUnit.SECONDS);
    }
}
