package com.agricontract.user.application.port;

// Runs work after the caller has its answer. A task that cannot be accepted is dropped with a warning.
public interface BackgroundTasks {
    void submit(Runnable task);
}
