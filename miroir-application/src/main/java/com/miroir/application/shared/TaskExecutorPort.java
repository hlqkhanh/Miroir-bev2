package com.miroir.application.shared;

public interface TaskExecutorPort {
    void submit(Runnable task);
}
