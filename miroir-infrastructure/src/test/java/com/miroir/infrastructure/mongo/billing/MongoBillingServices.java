package com.miroir.infrastructure.mongo.billing;

import com.miroir.application.billing.BillingCommands;
import com.miroir.application.shared.Store;

/** Convenient wiring for standalone local integration tests. Production uses Spring beans. */
public final class MongoBillingServices {

    private MongoBillingServices() {}

    public static BillingCommands commands(Store store) {
        var repository = new MongoBillingRepository(store);
        return new BillingCommands(
                repository,
                new MongoSubscriptionRepository(store),
                new MongoPaymentCheckoutRepository(
                        com.miroir.infrastructure.mongo.TestTransactions.template()),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.usecase.MigrateLegacySubscriptionUseCase(
                                new com.miroir.infrastructure.mongo.billing
                                        .MongoSubscriptionRepository(store))),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.usecase.RegisterTryOnTaskUseCase(
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store),
                                new com.miroir.application.billing.usecase.CheckShopTryOnUseCase(
                                        new MongoSubscriptionRepository(store)))),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.usecase.ActivateSubscriptionUseCase(
                                new MongoSubscriptionRepository(store),
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store))),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.usecase.CloseBillingCycleUseCase(
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store),
                                new MongoSubscriptionRepository(store))),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.usecase.RemindBillingCycleUseCase(
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store),
                                new MongoSubscriptionRepository(store))),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.usecase.MarkInvoiceOverdueUseCase(
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store))),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.usecase.SettleTryOnTaskUseCase(
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store),
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store),
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store))),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.usecase.ReconcileCommissionUseCase(
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store),
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store))),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.usecase.IssueInvoiceUseCase(
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store),
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store))),
                com.miroir.infrastructure.mongo.TestTransactions.proxy(
                        new com.miroir.application.billing.usecase.MarkInvoicePaidUseCase(
                                new com.miroir.infrastructure.mongo.billing.MongoBillingRepository(
                                        store))));
    }
}
