package com.miroir.infrastructure.shared;

import com.miroir.application.shared.TaskExecutorPort;
import java.util.concurrent.*;

public final class JdkTaskExecutor implements TaskExecutorPort, AutoCloseable {
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public void submit(Runnable task) {
        executor.submit(
                () -> {
                    try {
                        task.run();
                    } catch (RuntimeException e) {
                        System.getLogger(getClass().getName())
                                .log(System.Logger.Level.ERROR, "Background task failed", e);
                    }
                });
    }

    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }
}
