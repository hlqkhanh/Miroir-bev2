package com.miroir.application.billing;

import com.miroir.application.billing.model.*;
import com.miroir.domain.billing.model.PaymentCheckout;

import java.time.Instant;
import java.util.Map;

public interface PaymentCheckoutDetailsPort {
    PaymentOrderView insert(PaymentCheckout checkout, PaymentOrderDraft draft);

    void link(String id, PaymentLinkResult link, Instant now);

    void failure(String id, String message);

    void webhook(String id, Map<String, Object> raw);

    void providerStatus(String id, Map<String, Object> raw);

    void paymentReceived(String id, Map<String, Object> raw);

    boolean lacksSnapshot(String id);

    void legacySnapshot(String id, PaymentPlanMigration snapshot);
}
