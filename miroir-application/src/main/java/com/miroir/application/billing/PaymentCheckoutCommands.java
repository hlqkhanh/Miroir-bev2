package com.miroir.application.billing;

import com.miroir.application.billing.model.*;
import com.miroir.application.shared.*;
import com.miroir.domain.billing.model.PaymentCheckout;
import com.miroir.domain.billing.repository.PaymentCheckoutRepository;

import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.function.Consumer;

public class PaymentCheckoutCommands {
    private final PaymentCheckoutRepository payments;
    private final PaymentCheckoutDetailsPort details;

    public PaymentCheckoutCommands(
            PaymentCheckoutRepository payments, PaymentCheckoutDetailsPort details) {
        this.payments = payments;
        this.details = details;
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public PaymentOrderView create(PaymentOrderDraft draft) {
        return DomainFailures.translate(
                () -> details.insert(PaymentCheckout.create(draft.state()), draft));
    }

    private void change(String id, Consumer<PaymentCheckout> action) {
        DomainFailures.translate(
                () -> {
                    var order =
                            payments.find(id)
                                    .orElseThrow(
                                            () ->
                                                    new ApiFailure(
                                                            404, "Payment order was not found."));
                    action.accept(order);
                    payments.save(order);
                    return null;
                });
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void link(String id, PaymentLinkResult response) {
        change(id, order -> {});
        details.link(id, response, Instant.now());
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void fail(String id, String message, Map<String, Object> webhook) {
        change(id, order -> order.fail(Instant.now()));
        if (webhook == null) details.failure(id, message);
        else details.webhook(id, webhook);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void status(String id, String status, Map<String, Object> providerData) {
        change(id, order -> order.providerStatus(status, Instant.now()));
        details.providerStatus(id, providerData);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void invoicePaid(String id, Map<String, Object> providerData) {
        change(id, order -> order.invoicePaid(Instant.now()));
        details.webhook(id, providerData);
    }

    @Transactional(transactionManager = "mongoTransactionManager")
    public void migrate(String id, PaymentPlanMigration snapshot) {
        if (details.lacksSnapshot(id)) {
            change(
                    id,
                    order ->
                            order.migrateSnapshot(
                                    snapshot.plan().code(), snapshot.previousCycleId()));
            details.legacySnapshot(id, snapshot);
        }
    }
}
