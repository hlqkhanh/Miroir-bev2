package com.miroir.application.billing;

import com.miroir.application.billing.model.*;

import java.util.*;

public interface PaymentQueries {
    record Invoice(String id, long amount) {}

    Optional<PaymentOrderView> byId(String id);

    Optional<PaymentOrderView> byCode(long orderCode);

    Optional<PaymentOrderView> latestPending(String accountId, String invoiceId);

    boolean hasPending(String accountId);

    Optional<Invoice> payableInvoice(String invoiceId, String ownerId);

    Map<String, Object> presentation(PaymentOrderView order, PaymentResponseUpdate changes);

    Map<String, Object> publicStatus(PaymentOrderView order, PaymentResponseUpdate changes);
}
