package com.miroir.config;

@org.springframework.context.annotation.Configuration
public class TransactionalUseCasesConfig {

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.ActivateSubscriptionUseCase
            activateSubscriptionUseCase(
                    com.miroir.domain.billing.repository.SubscriptionRepository subscriptions,
                    com.miroir.domain.billing.repository.BillingCycleRepository cycles) {
        return new com.miroir.application.billing.usecase.ActivateSubscriptionUseCase(
                subscriptions, cycles);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.CloseBillingCycleUseCase closeBillingCycleUseCase(
            com.miroir.domain.billing.repository.BillingCycleRepository cycles,
            com.miroir.domain.billing.repository.SubscriptionRepository subscriptions) {
        return new com.miroir.application.billing.usecase.CloseBillingCycleUseCase(
                cycles, subscriptions);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.IssueInvoiceUseCase issueInvoiceUseCase(
            com.miroir.domain.billing.repository.BillingLedgerRepository ledger,
            com.miroir.domain.billing.repository.BillingInvoiceRepository invoices) {
        return new com.miroir.application.billing.usecase.IssueInvoiceUseCase(ledger, invoices);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.MarkInvoiceOverdueUseCase
            markInvoiceOverdueUseCase(
                    com.miroir.domain.billing.repository.BillingInvoiceRepository invoices) {
        return new com.miroir.application.billing.usecase.MarkInvoiceOverdueUseCase(invoices);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.MarkInvoicePaidUseCase markInvoicePaidUseCase(
            com.miroir.domain.billing.repository.BillingInvoiceRepository invoices) {
        return new com.miroir.application.billing.usecase.MarkInvoicePaidUseCase(invoices);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.MigrateLegacySubscriptionUseCase
            migrateLegacySubscriptionUseCase(
                    com.miroir.domain.billing.repository.LegacySubscriptionRepository
                            subscriptions) {
        return new com.miroir.application.billing.usecase.MigrateLegacySubscriptionUseCase(
                subscriptions);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.ReconcileCommissionUseCase
            reconcileCommissionUseCase(
                    com.miroir.domain.billing.repository.CommissionRepository orders,
                    com.miroir.domain.billing.repository.BillingLedgerRepository ledger) {
        return new com.miroir.application.billing.usecase.ReconcileCommissionUseCase(
                orders, ledger);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.ReconcileRefundBillingUseCase
            reconcileRefundBillingUseCase(
                    com.miroir.application.billing.BillingMaintenancePort candidates,
                    com.miroir.application.billing.BillingSupport billing) {
        return new com.miroir.application.billing.usecase.ReconcileRefundBillingUseCase(
                candidates, billing);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.RegisterTryOnTaskUseCase registerTryOnTaskUseCase(
            com.miroir.domain.billing.repository.TryOnTaskRepository tasks,
            com.miroir.application.billing.usecase.CheckShopTryOnUseCase eligibility) {
        return new com.miroir.application.billing.usecase.RegisterTryOnTaskUseCase(
                tasks, eligibility);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.RemindBillingCycleUseCase
            remindBillingCycleUseCase(
                    com.miroir.domain.billing.repository.BillingCycleRepository cycles,
                    com.miroir.domain.billing.repository.SubscriptionRepository subscriptions) {
        return new com.miroir.application.billing.usecase.RemindBillingCycleUseCase(
                cycles, subscriptions);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.SettleTryOnTaskUseCase settleTryOnTaskUseCase(
            com.miroir.domain.billing.repository.BillingCycleRepository cycles,
            com.miroir.domain.billing.repository.TryOnTaskRepository tasks,
            com.miroir.domain.billing.repository.BillingLedgerRepository ledger) {
        return new com.miroir.application.billing.usecase.SettleTryOnTaskUseCase(
                cycles, tasks, ledger);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.catalog.usecase.ChangeProductStatusUseCase
            changeProductStatusUseCase(
                    com.miroir.domain.catalog.repository.ProductRepository products,
                    com.miroir.application.catalog.ProductDetailsPort details) {
        return new com.miroir.application.catalog.usecase.ChangeProductStatusUseCase(
                products, details);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.catalog.usecase.ClearProductFieldUseCase clearProductFieldUseCase(
            com.miroir.domain.catalog.repository.ProductRepository products,
            com.miroir.application.catalog.ProductDetailsPort details) {
        return new com.miroir.application.catalog.usecase.ClearProductFieldUseCase(
                products, details);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.catalog.usecase.DeleteProductUseCase deleteProductUseCase(
            com.miroir.domain.catalog.repository.ProductRepository products,
            com.miroir.application.catalog.ProductDetailsPort details) {
        return new com.miroir.application.catalog.usecase.DeleteProductUseCase(products, details);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.catalog.usecase.SaveProductUseCase saveProductUseCase(
            com.miroir.domain.catalog.repository.ProductRepository products,
            com.miroir.application.catalog.ProductDetailsPort details) {
        return new com.miroir.application.catalog.usecase.SaveProductUseCase(products, details);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.commerce.usecase.AddCartItemUseCase addCartItemUseCase(
            com.miroir.domain.commerce.repository.CartRepository carts,
            com.miroir.domain.inventory.InventoryRepository stock,
            com.miroir.application.catalog.CatalogSupport catalog) {
        return new com.miroir.application.commerce.usecase.AddCartItemUseCase(
                carts,
                stock,
                shopId ->
                        catalog.eligibleShops().stream()
                                .anyMatch(
                                        shop -> java.util.Objects.equals(shopId, shop.get("id"))));
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.commerce.usecase.ChangeCartItemUseCase changeCartItemUseCase(
            com.miroir.domain.commerce.repository.CartRepository carts,
            com.miroir.domain.inventory.InventoryRepository stock) {
        return new com.miroir.application.commerce.usecase.ChangeCartItemUseCase(carts, stock);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.commerce.usecase.NotifyOverdueTransferUseCase
            notifyOverdueTransferUseCase(
                    com.miroir.application.commerce.OrderMaintenancePort orders,
                    com.miroir.application.notification.NotificationSupport notifications) {
        return new com.miroir.application.commerce.usecase.NotifyOverdueTransferUseCase(
                orders, notifications);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.conversation.usecase.ReadConversationUseCase
            readConversationUseCase(
                    com.miroir.domain.conversation.repository.ConversationRepository
                            conversations) {
        return new com.miroir.application.conversation.usecase.ReadConversationUseCase(
                conversations);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.conversation.usecase.SendChatMessageUseCase
            sendChatMessageUseCase(
                    com.miroir.domain.conversation.repository.ConversationRepository conversations,
                    com.miroir.application.conversation.ChatMessagePort messages) {
        return new com.miroir.application.conversation.usecase.SendChatMessageUseCase(
                conversations, messages);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.identity.usecase.ChangeOwnerAccountStatusUseCase
            changeOwnerAccountStatusUseCase(
                    com.miroir.domain.identity.repository.AccountRepository accounts) {
        return new com.miroir.application.identity.usecase.ChangeOwnerAccountStatusUseCase(
                accounts);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.identity.usecase.CreateShopUseCase createShopUseCase(
            com.miroir.domain.identity.repository.ShopRepository shops,
            com.miroir.application.identity.ShopDetailsPort details) {
        return new com.miroir.application.identity.usecase.CreateShopUseCase(shops, details);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.identity.usecase.DeleteCustomerAccountUseCase
            deleteCustomerAccountUseCase(
                    com.miroir.domain.identity.repository.AccountMaintenanceRepository accounts) {
        return new com.miroir.application.identity.usecase.DeleteCustomerAccountUseCase(accounts);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.identity.usecase.DeleteCustomersUseCase deleteCustomersUseCase(
            com.miroir.domain.identity.repository.CustomerAdministrationRepository customers) {
        return new com.miroir.application.identity.usecase.DeleteCustomersUseCase(customers);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.identity.usecase.RegisterAccountUseCase registerAccountUseCase(
            com.miroir.domain.identity.repository.AccountRepository accounts,
            com.miroir.application.shared.SecurityPort security) {
        return new com.miroir.application.identity.usecase.RegisterAccountUseCase(
                accounts, security);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.identity.usecase.SaveAdminShopUseCase saveAdminShopUseCase(
            com.miroir.domain.identity.repository.ShopRepository shops,
            com.miroir.application.identity.ShopDetailsPort details) {
        return new com.miroir.application.identity.usecase.SaveAdminShopUseCase(shops, details);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.identity.usecase.SeedAdminUserUseCase seedAdminUserUseCase(
            com.miroir.domain.identity.repository.AccountRepository accounts,
            com.miroir.application.shared.SecurityPort security) {
        return new com.miroir.application.identity.usecase.SeedAdminUserUseCase(accounts, security);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.identity.usecase.UpdateAccountProfileUseCase
            updateAccountProfileUseCase(
                    com.miroir.domain.identity.repository.AccountRepository accounts,
                    com.miroir.application.identity.AccountProfilePort profiles) {
        return new com.miroir.application.identity.usecase.UpdateAccountProfileUseCase(
                accounts, profiles);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.identity.usecase.UpdateShopUseCase updateShopUseCase(
            com.miroir.domain.identity.repository.ShopRepository shops,
            com.miroir.application.identity.ShopDetailsPort details) {
        return new com.miroir.application.identity.usecase.UpdateShopUseCase(shops, details);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.returns.usecase.CreateDisputeUseCase createDisputeUseCase(
            com.miroir.application.returns.DisputeCreationPort creation) {
        return new com.miroir.application.returns.usecase.CreateDisputeUseCase(creation);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.returns.usecase.CreateReturnUseCase createReturnUseCase(
            com.miroir.application.returns.ReturnDetailsPort details) {
        return new com.miroir.application.returns.usecase.CreateReturnUseCase(details);
    }

    @org.springframework.context.annotation.Bean()
    public com.miroir.application.billing.usecase.CheckShopTryOnUseCase checkShopTryOnUseCase(
            com.miroir.domain.billing.repository.SubscriptionRepository subscriptions) {
        return new com.miroir.application.billing.usecase.CheckShopTryOnUseCase(subscriptions);
    }

    @org.springframework.context.annotation.Bean
    public com.miroir.application.identity.PasswordResetTransactions passwordResetTransactions(
            com.miroir.domain.identity.repository.ResetChallengeRepository resets,
            com.miroir.application.shared.SecurityPort security,
            org.springframework.core.env.Environment env) {
        return new com.miroir.application.identity.PasswordResetTransactions(
                resets,
                security,
                Integer.parseInt(env.getProperty("PASSWORD_RESET_OTP_TTL_MINUTES", "10")));
    }

    @org.springframework.context.annotation.Bean
    public com.miroir.application.identity.PasswordResetCommands passwordResetCommands(
            com.miroir.application.identity.PasswordResetTransactions transactions,
            com.miroir.application.identity.ResetMailPort mail,
            org.springframework.core.env.Environment env) {
        return new com.miroir.application.identity.PasswordResetCommands(
                transactions,
                mail,
                Integer.parseInt(env.getProperty("PASSWORD_RESET_OTP_TTL_MINUTES", "10")));
    }
}
