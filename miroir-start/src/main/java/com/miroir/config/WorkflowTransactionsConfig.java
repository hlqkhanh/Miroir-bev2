package com.miroir.config;

@org.springframework.context.annotation.Configuration
public class WorkflowTransactionsConfig {

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.catalog.ImportProductRowUseCase importProductRowUseCase(
            com.miroir.application.catalog.usecase.SaveProductUseCase productCommands,
            com.miroir.application.catalog.ProductEmbeddingPort embeddings) {
        return new com.miroir.application.catalog.ImportProductRowUseCase(
                productCommands, embeddings);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.commerce.ExpireAndNotifyOrderUseCase expireAndNotifyOrderUseCase(
            com.miroir.application.commerce.OrderCommandContext commands,
            com.miroir.application.notification.NotificationSupport notifications) {
        return new com.miroir.application.commerce.ExpireAndNotifyOrderUseCase(
                commands, notifications);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.ActivateInvoicePaymentUseCase
            activateInvoicePaymentUseCase(
                    com.miroir.application.billing.BillingSupport billing,
                    com.miroir.application.billing.PaymentCheckoutCommands commands) {
        return new com.miroir.application.billing.ActivateInvoicePaymentUseCase(billing, commands);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.identity.usecase.CloseShopOwnerAccountUseCase
            closeShopOwnerAccountUseCase(
                    com.miroir.domain.identity.repository.AccountRepository accounts,
                    com.miroir.domain.identity.repository.AccountMaintenanceRepository maintenance,
                    com.miroir.domain.identity.repository.MediaDeletionRepository mediaJobs,
                    com.miroir.application.shared.SecurityPort security) {
        return new com.miroir.application.identity.usecase.CloseShopOwnerAccountUseCase(
                accounts, maintenance, mediaJobs, security);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.BillingMaintenanceTransactions
            billingMaintenanceTransactions(
                    com.miroir.application.billing.BillingSupport billing,
                    com.miroir.application.notification.NotificationSupport notifications) {
        return new com.miroir.application.billing.usecase.BillingMaintenanceTransactions(
                billing, notifications);
    }
}
