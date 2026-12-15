package com.miroir.application.billing;

import com.miroir.application.billing.usecase.*;
import com.miroir.domain.billing.repository.*;

public final class BillingCommands {

    public final CheckShopTryOnUseCase eligibility;

    public final RegisterTryOnTaskUseCase register;

    public final CloseBillingCycleUseCase close;

    public final RemindBillingCycleUseCase remind;

    public final MarkInvoiceOverdueUseCase overdue;

    public final ActivateSubscriptionUseCase activate;

    public final SettleTryOnTaskUseCase settle;

    public final ReconcileCommissionUseCase commission;

    public final IssueInvoiceUseCase invoice;

    public final MarkInvoicePaidUseCase paid;

    public final BillingViewPort views;

    public final PaymentCheckoutDetailsPort paymentDocuments;

    public final MigrateLegacySubscriptionUseCase migrateLegacy;

    public BillingCommands(
            BillingViewPort views,
            SubscriptionRepository subscriptions,
            PaymentCheckoutDetailsPort paymentDocuments,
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
                    transactionalMarkInvoicePaidUseCase) {
        this.paymentDocuments = paymentDocuments;
        migrateLegacy = transactionalMigrateLegacySubscriptionUseCase;
        eligibility = new CheckShopTryOnUseCase(subscriptions);
        register = transactionalRegisterTryOnTaskUseCase;
        activate = transactionalActivateSubscriptionUseCase;
        close = transactionalCloseBillingCycleUseCase;
        remind = transactionalRemindBillingCycleUseCase;
        overdue = transactionalMarkInvoiceOverdueUseCase;
        settle = transactionalSettleTryOnTaskUseCase;
        commission = transactionalReconcileCommissionUseCase;
        invoice = transactionalIssueInvoiceUseCase;
        paid = transactionalMarkInvoicePaidUseCase;
        this.views = views;
    }
}
