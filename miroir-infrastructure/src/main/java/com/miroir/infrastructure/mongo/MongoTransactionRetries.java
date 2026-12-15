package com.miroir.infrastructure.mongo;

import com.mongodb.MongoException;

import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.Pointcut;
import org.springframework.aop.ProxyMethodInvocation;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.core.Ordered;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.lang.reflect.Method;
import java.time.Duration;

/** Retry the complete database transaction only when Mongo explicitly marks it transient. */
public final class MongoTransactionRetries extends DefaultPointcutAdvisor {
    private static final Duration RETRY_WINDOW = Duration.ofSeconds(120);

    public MongoTransactionRetries() {
        super(
                transactionalMethods(),
                (org.aopalliance.intercept.MethodInterceptor) MongoTransactionRetries::invoke);
        // Retry must surround TransactionInterceptor so every attempt obtains a fresh session.
        setOrder(Ordered.LOWEST_PRECEDENCE - 1);
    }

    private static Pointcut transactionalMethods() {
        var attributes = new AnnotationTransactionAttributeSource();
        return new StaticMethodMatcherPointcut() {
            @Override
            public boolean matches(Method method, Class<?> type) {
                return type.getName().startsWith("com.miroir.application.")
                        && attributes.getTransactionAttribute(method, type) != null;
            }
        };
    }

    private static Object invoke(MethodInvocation invocation) throws Throwable {
        if (TransactionSynchronizationManager.isActualTransactionActive())
            return invocation.proceed();
        long deadline = System.nanoTime() + RETRY_WINDOW.toNanos();
        for (; ; ) {
            try {
                return ((ProxyMethodInvocation) invocation).invocableClone().proceed();
            } catch (Throwable failure) {
                if (!transientTransaction(failure) || System.nanoTime() >= deadline) throw failure;
                Thread.sleep(5);
            }
        }
    }

    static boolean transientTransaction(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof MongoException mongo
                    && mongo.hasErrorLabel(MongoException.TRANSIENT_TRANSACTION_ERROR_LABEL)
                    && !mongo.hasErrorLabel(MongoException.UNKNOWN_TRANSACTION_COMMIT_RESULT_LABEL))
                return true;
        }
        return false;
    }
}
