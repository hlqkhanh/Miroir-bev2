package com.miroir.infrastructure.mongo;

import com.mongodb.MongoException;

import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;

import java.time.Duration;

/** An uncertain commit result retries commit itself, never the business operation. */
public final class RetryingMongoTransactionManager extends MongoTransactionManager {
    public RetryingMongoTransactionManager(MongoDatabaseFactory factory) {
        super(factory);
    }

    @Override
    protected void doCommit(MongoTransactionObject transaction) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(120).toNanos();
        for (; ; ) {
            try {
                super.doCommit(transaction);
                return;
            } catch (MongoException failure) {
                if (!failure.hasErrorLabel(MongoException.UNKNOWN_TRANSACTION_COMMIT_RESULT_LABEL)
                        || System.nanoTime() >= deadline) throw failure;
            }
        }
    }
}
