package com.agricontract.user.infrastructure.scheduling;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.user.application.port.BackgroundTasks;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

// Two threads and a short queue: enough for the rate-limited public recovery step, and a flood cannot pile up.
// The caller's correlationId goes with the task (D185); LayerRules lists this class as an exception for that reason.
@Component
@Slf4j
public class BoundedBackgroundTasks implements BackgroundTasks {

    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(100));

    @Override
    public void submit(Runnable task) {
        String correlationId = CorrelationIds.current().orElse(null);
        try {
            executor.execute(() -> {
                try (CorrelationIds.Scope ignored = CorrelationIds.open(correlationId)) {
                    task.run();
                }
            });
        } catch (RejectedExecutionException full) {
            log.warn("event=background_task_dropped reason=queue_full");
        }
    }

    @PreDestroy
    void stop() throws InterruptedException {
        executor.shutdown();
        executor.awaitTermination(10, TimeUnit.SECONDS);
    }
}
