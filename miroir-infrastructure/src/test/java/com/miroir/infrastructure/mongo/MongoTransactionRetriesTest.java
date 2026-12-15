package com.miroir.infrastructure.mongo;

import static org.junit.jupiter.api.Assertions.*;

import com.mongodb.MongoException;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.*;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.*;

import java.util.concurrent.atomic.AtomicInteger;

class MongoTransactionRetriesTest {
    @Configuration
    @EnableTransactionManagement
    static class Config {
        @Bean
        @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
        static MongoTransactionRetries retries() {
            return new MongoTransactionRetries();
        }

        @Bean
        CountingTransactions mongoTransactionManager() {
            return new CountingTransactions();
        }

        @Bean
        com.miroir.application.shared.TransactionRetryProbe probe() {
            return new com.miroir.application.shared.TransactionRetryProbe();
        }
    }

    static class CountingTransactions extends AbstractPlatformTransactionManager {
        final AtomicInteger starts = new AtomicInteger(),
                commits = new AtomicInteger(),
                rollbacks = new AtomicInteger();

        protected Object doGetTransaction() {
            return new Object();
        }

        protected void doBegin(Object transaction, TransactionDefinition definition) {
            starts.incrementAndGet();
        }

        protected void doCommit(DefaultTransactionStatus status) {
            commits.incrementAndGet();
        }

        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks.incrementAndGet();
        }
    }

    @Test
    void springBeanRetriesOutsideTheTransactionAndCommitsOnlyTheSuccessfulAttempt() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var transactions = context.getBean(CountingTransactions.class);
            var probe = context.getBean(com.miroir.application.shared.TransactionRetryProbe.class);
            var mongo = new MongoException(112, "Local transaction conflict");
            mongo.addLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL);
            assertEquals(
                    2, probe.execute(new DataAccessResourceFailureException("Transient", mongo)));
            assertEquals(2, transactions.starts.get());
            assertEquals(1, transactions.rollbacks.get());
            assertEquals(1, transactions.commits.get());
        }
    }

    @Test
    void uncertainCommitIsNeverRetriedAsABusinessOperation() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var probe = context.getBean(com.miroir.application.shared.TransactionRetryProbe.class);
            var mongo = new MongoException(91, "Commit result unknown");
            mongo.addLabel(MongoException.UNKNOWN_TRANSACTION_COMMIT_RESULT_LABEL);
            assertThrows(MongoException.class, () -> probe.execute(mongo));
            assertEquals(1, probe.attempts());
        }
    }

    @Test
    void ordinaryValidationFailureIsNeverRetried() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var probe = context.getBean(com.miroir.application.shared.TransactionRetryProbe.class);
            assertThrows(
                    IllegalArgumentException.class,
                    () -> probe.execute(new IllegalArgumentException("Invalid input")));
            assertEquals(1, probe.attempts());
        }
    }
}
