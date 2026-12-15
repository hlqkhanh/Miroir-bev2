package com.miroir.application.billing;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.shared.*;

import java.util.*;

public class ActivateInvoicePaymentUseCase {

    public ActivateInvoicePaymentUseCase(BillingSupport billing, PaymentCheckoutCommands commands) {
        this.billing = billing;
        this.commands = commands;
    }

    private final BillingSupport billing;

    private final PaymentCheckoutCommands commands;

    @org.springframework.transaction.annotation.Transactional(
            transactionManager = "mongoTransactionManager")
    public void execute(
            String invoiceId, long orderCode, String paymentId, java.util.Map<String, Object> raw) {
        billing.markInvoicePaid(invoiceId, orderCode);
        commands.invoicePaid(paymentId, raw);
        return;
    }
}
