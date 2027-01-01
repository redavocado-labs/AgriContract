package com.agricontract.archfixture.infrastructure;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.scheduling.annotation.Async;

public class ThreadHopper {
    @Async
    public void annotated() {}

    public void future() {
        CompletableFuture.runAsync(() -> {});
    }

    public void executor() {
        ExecutorService pool = Executors.newFixedThreadPool(1);
        pool.submit(() -> {});
    }

    public void thread() {
        new Thread(() -> {}).start();
    }

    public void stream() {
        List.of(1).parallelStream().forEach(x -> {});
    }
}
