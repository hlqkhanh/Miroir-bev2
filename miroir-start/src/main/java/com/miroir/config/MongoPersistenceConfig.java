package com.miroir.config;

import com.miroir.infrastructure.mongo.MongoStore;
import com.mongodb.client.MongoClient;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/** Both typed repositories and compatibility queries participate in the same Mongo session. */
@Configuration
@EnableTransactionManagement
public class MongoPersistenceConfig {
    @Bean
    public com.miroir.application.identity.ShopQueries shopQueries(MongoTemplate mongo) {
        return new com.miroir.infrastructure.mongo.identity.MongoShopQueries(mongo);
    }

    @Bean
    public com.miroir.application.identity.IdentityQueries identityQueries(MongoTemplate mongo) {
        return new com.miroir.infrastructure.mongo.identity.MongoIdentityQueries(mongo);
    }

    @Bean
    public com.miroir.application.billing.PaymentQueries paymentQueries(MongoTemplate mongo) {
        return new com.miroir.infrastructure.mongo.billing.MongoPaymentQueries(mongo);
    }

    @Bean
    public com.miroir.application.billing.BillingQueries billingQueries(MongoStore store) {
        return new com.miroir.infrastructure.mongo.billing.MongoBillingQueries(store);
    }

    @Bean
    public com.miroir.application.commerce.CartReadPort cartReads(
            MongoTemplate mongo, com.miroir.application.catalog.CatalogSupport catalog) {
        return new com.miroir.infrastructure.mongo.commerce.MongoCartReadAdapter(mongo, catalog);
    }

    @Bean
    public com.miroir.application.catalog.ProductManagementQueries productManagementQueries(
            MongoStore store,
            com.miroir.domain.billing.repository.SubscriptionRepository subscriptions) {
        return new com.miroir.infrastructure.mongo.catalog.MongoProductManagementQueries(
                store, subscriptions);
    }

    @Bean
    @org.springframework.context.annotation.Role(
            org.springframework.beans.factory.config.BeanDefinition.ROLE_INFRASTRUCTURE)
    public static com.miroir.infrastructure.mongo.MongoTransactionRetries
            mongoTransactionRetries() {
        return new com.miroir.infrastructure.mongo.MongoTransactionRetries();
    }

    @Bean
    public com.miroir.infrastructure.mongo.billing.MongoSubscriptionRepository subscriptions(
            MongoStore store,
            com.miroir.application.catalog.CatalogCacheOutboxPort catalogOutbox) {
        return new com.miroir.infrastructure.mongo.billing.MongoSubscriptionRepository(
                store, catalogOutbox);
    }

    @Bean(destroyMethod = "")
    public MongoClient mongoClient(MongoStore store) {
        return store.client();
    }

    @Bean(destroyMethod = "")
    public MongoDatabaseFactory mongoDatabaseFactory(MongoStore store) {
        return store.template().getMongoDatabaseFactory();
    }

    @Bean
    public MongoTemplate mongoTemplate(MongoStore store) {
        return store.template();
    }

    @Bean
    public MongoTransactionManager mongoTransactionManager(MongoStore store) {
        return store.transactionManager();
    }
}
