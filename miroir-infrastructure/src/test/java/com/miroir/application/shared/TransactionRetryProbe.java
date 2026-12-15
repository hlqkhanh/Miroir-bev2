package com.miroir.application.shared;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.atomic.AtomicInteger;

/** Fixture has the application package so the production advisor's scope is exercised unchanged. */
public class TransactionRetryProbe {
    private final AtomicInteger attempts = new AtomicInteger();

    @Transactional(transactionManager = "mongoTransactionManager")
    public int execute(RuntimeException firstFailure) {
        if (!TransactionSynchronizationManager.isActualTransactionActive())
            throw new AssertionError("A transaction must be active on every attempt");
        int attempt = attempts.incrementAndGet();
        if (attempt == 1) throw firstFailure;
        return attempt;
    }

    public int attempts() {
        return attempts.get();
    }
}
