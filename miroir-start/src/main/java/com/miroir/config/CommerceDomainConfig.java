package com.miroir.config;

import com.miroir.application.shared.Store;
import com.miroir.domain.commerce.repository.CartRepository;
import com.miroir.domain.inventory.InventoryRepository;
import com.miroir.infrastructure.mongo.commerce.MongoCartRepository;
import com.miroir.infrastructure.mongo.inventory.MongoInventoryRepository;

import org.springframework.context.annotation.*;

@Configuration
public class CommerceDomainConfig {

    @Bean
    public com.miroir.domain.identity.repository.AccountMaintenanceRepository accountMaintenance(
            Store store,
            com.miroir.application.catalog.CatalogCacheOutboxPort catalogOutbox) {
        return new com.miroir.infrastructure.mongo.identity.MongoAccountMaintenanceRepository(
                store, catalogOutbox);
    }

    @Bean
    public com.miroir.domain.identity.repository.MediaDeletionRepository mediaDeletionJobs(
            Store store) {
        return new com.miroir.infrastructure.mongo.identity.MongoMediaDeletionRepository(store);
    }

    @Bean
    public com.miroir.application.billing.BillingMaintenancePort billingMaintenance(Store store) {
        return new com.miroir.infrastructure.mongo.billing.MongoBillingMaintenanceAdapter(store);
    }

    @Bean
    public com.miroir.application.commerce.OrderMaintenancePort orderMaintenance(Store store) {
        return new com.miroir.infrastructure.mongo.commerce.MongoOrderMaintenanceAdapter(store);
    }

    @Bean
    public com.miroir.application.styling.TryOnTaskOutcomePort tryOnOutcomes(Store store) {
        return new com.miroir.infrastructure.mongo.billing.MongoTryOnTaskOutcomeAdapter(store);
    }

    @Bean
    public com.miroir.infrastructure.mongo.returns.MongoDisputeRepository disputeRepository(
            org.springframework.data.mongodb.core.MongoTemplate mongo) {
        return new com.miroir.infrastructure.mongo.returns.MongoDisputeRepository(mongo);
    }

    @Bean
    public com.miroir.application.returns.DisputeCommandContext disputeCommands(
            com.miroir.domain.returns.repository.DisputeRepository disputes,
            com.miroir.application.returns.ReturnAccessPort access) {
        return new com.miroir.application.returns.DisputeCommandContext(disputes, access);
    }

    @Bean
    public com.miroir.infrastructure.mongo.conversation.MongoConversationRepository conversations(
            Store store) {
        return new com.miroir.infrastructure.mongo.conversation.MongoConversationRepository(store);
    }

    @Bean
    public com.miroir.infrastructure.mongo.identity.MongoAccountRepository accounts(
            Store store,
            org.springframework.data.mongodb.core.MongoTemplate mongoTemplate,
            com.miroir.application.catalog.CatalogCacheOutboxPort catalogOutbox) {
        return new com.miroir.infrastructure.mongo.identity.MongoAccountRepository(
                mongoTemplate, catalogOutbox);
    }

    @Bean
    public CartRepository cartRepository(
            Store store, org.springframework.data.mongodb.core.MongoTemplate mongoTemplate) {
        return new MongoCartRepository(mongoTemplate);
    }

    @Bean
    public InventoryRepository inventoryRepository(
            Store store,
            org.springframework.data.mongodb.core.MongoTemplate mongoTemplate,
            com.miroir.application.catalog.CatalogCacheOutboxPort catalogOutbox) {
        return new MongoInventoryRepository(mongoTemplate, catalogOutbox);
    }

    @Bean
    public com.miroir.infrastructure.mongo.commerce.MongoOrderRepository orderRepository(
            Store store,
            org.springframework.data.mongodb.core.MongoTemplate mongoTemplate,
            com.miroir.application.catalog.CatalogCacheOutboxPort catalogOutbox) {
        return new com.miroir.infrastructure.mongo.commerce.MongoOrderRepository(
                mongoTemplate, catalogOutbox);
    }

    @Bean
    public com.miroir.application.identity.WelcomeOfferPort welcomeOffers(Store store) {
        return new com.miroir.infrastructure.mongo.commerce.MongoWelcomeOfferAdapter(store);
    }

    @Bean
    public com.miroir.application.commerce.OrderCommandContext orderCommands(
            com.miroir.domain.commerce.repository.OrderRepository orders,
            InventoryRepository stock,
            com.miroir.application.identity.WelcomeOfferPort offers,
            com.miroir.application.commerce.OrderAccessPort access) {
        return new com.miroir.application.commerce.OrderCommandContext(
                orders, stock, offers, access);
    }

    @Bean
    public com.miroir.infrastructure.mongo.billing.MongoBillingRepository billingRepository(
            Store store,
            com.miroir.application.catalog.CatalogCacheOutboxPort catalogOutbox) {
        return new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                store, catalogOutbox);
    }

    @Bean
    public com.miroir.application.billing.BillingCommands billingCommands(
            com.miroir.infrastructure.mongo.billing.MongoBillingRepository repository,
            com.miroir.infrastructure.mongo.billing.MongoSubscriptionRepository subscriptions,
            Store store,
            com.miroir.application.billing.usecase.MigrateLegacySubscriptionUseCase
                    transactionalMigrateLegacySubscriptionUseCase,
            com.miroir.application.billing.usecase.RegisterTryOnTaskUseCase
                    transactionalRegisterTryOnTaskUseCase,
            com.miroir.application.billing.usecase.ActivateSubscriptionUseCase
                    transactionalActivateSubscriptionUseCase,
            com.miroir.application.billing.usecase.CloseBillingCycleUseCase
                    transactionalCloseBillingCycleUseCase,
            com.miroir.application.billing.usecase.RemindBillingCycleUseCase
                    transactionalRemindBillingCycleUseCase,
            com.miroir.application.billing.usecase.MarkInvoiceOverdueUseCase
                    transactionalMarkInvoiceOverdueUseCase,
            com.miroir.application.billing.usecase.SettleTryOnTaskUseCase
                    transactionalSettleTryOnTaskUseCase,
            com.miroir.application.billing.usecase.ReconcileCommissionUseCase
                    transactionalReconcileCommissionUseCase,
            com.miroir.application.billing.usecase.IssueInvoiceUseCase
                    transactionalIssueInvoiceUseCase,
            com.miroir.application.billing.usecase.MarkInvoicePaidUseCase
                    transactionalMarkInvoicePaidUseCase,
            org.springframework.data.mongodb.core.MongoTemplate mongoTemplate) {
        return new com.miroir.application.billing.BillingCommands(
                repository,
                subscriptions,
                new com.miroir.infrastructure.mongo.billing.MongoPaymentCheckoutRepository(
                        mongoTemplate),
                transactionalMigrateLegacySubscriptionUseCase,
                transactionalRegisterTryOnTaskUseCase,
                transactionalActivateSubscriptionUseCase,
                transactionalCloseBillingCycleUseCase,
                transactionalRemindBillingCycleUseCase,
                transactionalMarkInvoiceOverdueUseCase,
                transactionalSettleTryOnTaskUseCase,
                transactionalReconcileCommissionUseCase,
                transactionalIssueInvoiceUseCase,
                transactionalMarkInvoicePaidUseCase);
    }

    @Bean
    public com.miroir.infrastructure.mongo.commerce.MongoCheckoutAdapter checkoutPersistence(
            Store store) {
        return new com.miroir.infrastructure.mongo.commerce.MongoCheckoutAdapter(store);
    }

    @Bean
    public com.miroir.application.commerce.OrderAccessPort orderAccess(
            com.miroir.application.identity.IdentitySupport identity) {
        return owner -> identity.ownerShopId(owner);
    }

    @Bean
    public com.miroir.infrastructure.mongo.catalog.MongoProductRepository productRepository(
            Store store,
            org.springframework.data.mongodb.core.MongoTemplate mongoTemplate,
            com.miroir.application.catalog.image.ProductImageWork imageWork,
            com.miroir.application.catalog.CatalogCacheOutboxPort catalogOutbox) {
        return new com.miroir.infrastructure.mongo.catalog.MongoProductRepository(
                store, mongoTemplate, imageWork, catalogOutbox);
    }

    @Bean
    public com.miroir.infrastructure.mongo.identity.MongoShopRepository shopRepository(
            Store store,
            org.springframework.data.mongodb.core.MongoTemplate mongoTemplate,
            com.miroir.application.catalog.CatalogCacheOutboxPort catalogOutbox) {
        return new com.miroir.infrastructure.mongo.identity.MongoShopRepository(
                mongoTemplate, catalogOutbox);
    }

    @Bean
    public com.miroir.infrastructure.mongo.returns.MongoReturnRepository returnRepository(
            org.springframework.data.mongodb.core.MongoTemplate mongo) {
        return new com.miroir.infrastructure.mongo.returns.MongoReturnRepository(mongo);
    }

    @Bean
    public com.miroir.application.returns.ReturnAccessPort returnAccess(
            Store store, com.miroir.application.identity.IdentitySupport identity) {
        return new com.miroir.application.returns.ReturnAccessPort() {

            public String shopIdForOwner(String owner) {
                return identity.ownerShopId(owner);
            }

            public boolean activeAdmin(String admin) {
                return store.one(
                                "admin_users",
                                com.miroir.domain.shared.Values.m("id", admin, "status", "active"))
                        != null;
            }
        };
    }

    @Bean
    public com.miroir.application.returns.ReturnCommandContext returnCommands(
            com.miroir.domain.returns.repository.ReturnRepository returns,
            InventoryRepository inventory,
            com.miroir.application.returns.ReturnAccessPort access) {
        return new com.miroir.application.returns.ReturnCommandContext(returns, inventory, access);
    }
}
