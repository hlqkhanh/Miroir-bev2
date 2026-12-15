package com.miroir.infrastructure.mongo;

import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/** Integration fixtures use the same annotation interceptor and retry advisor as Spring beans. */
public final class TestTransactions {
    private static final InheritableThreadLocal<PlatformTransactionManager> MANAGER =
            new InheritableThreadLocal<>();
    private static final InheritableThreadLocal<org.springframework.data.mongodb.core.MongoTemplate>
            TEMPLATE = new InheritableThreadLocal<>();

    private TestTransactions() {}

    public static MongoStore fixture(MongoStore store) {
        MANAGER.set(store.transactionManager());
        TEMPLATE.set(store.template());
        return store;
    }

    public static org.springframework.data.mongodb.core.MongoTemplate template() {
        return java.util.Objects.requireNonNull(
                TEMPLATE.get(), "Register the local Mongo fixture first.");
    }

    public static org.springframework.data.mongodb.core.MongoTemplate rejectInserts(
            String collection) {
        var template = template();
        return new org.springframework.data.mongodb.core.MongoTemplate(
                template.getMongoDatabaseFactory(), template.getConverter()) {
            @Override
            public <T> T insert(T document, String name) {
                if (collection.equals(name))
                    throw new IllegalStateException("Injected local insert failure");
                return super.insert(document, name);
            }
        };
    }

    public static org.springframework.data.mongodb.core.MongoTemplate rejectPlanSnapshots() {
        var template = template();
        return new org.springframework.data.mongodb.core.MongoTemplate(
                template.getMongoDatabaseFactory(), template.getConverter()) {
            @Override
            public com.mongodb.client.result.UpdateResult updateFirst(
                    org.springframework.data.mongodb.core.query.Query query,
                    org.springframework.data.mongodb.core.query.UpdateDefinition update,
                    Class<?> entityType) {
                if (entityType == com.miroir.infrastructure.mongo.billing.PaymentOrderDocument.class
                        && query.getQueryObject().containsKey("planSnapshot"))
                    throw new IllegalStateException("Injected local plan snapshot failure");
                return super.updateFirst(query, update, entityType);
            }
        };
    }

    @SuppressWarnings("unchecked")
    public static <T> T proxy(T target) {
        var manager = MANAGER.get();
        if (manager == null)
            throw new IllegalStateException("Register the local Mongo fixture first.");
        var factory = new ProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAdvisor(new MongoTransactionRetries());
        factory.addAdvice(
                new TransactionInterceptor(manager, new AnnotationTransactionAttributeSource()));
        return (T) factory.getProxy();
    }
}
