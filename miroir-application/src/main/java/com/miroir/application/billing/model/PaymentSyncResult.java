package com.miroir.application.billing.model;

public record PaymentSyncResult(PaymentOrderView order, PaymentResponseUpdate changes) {
    public String status() {
        return changes.status() == null ? order.state().status() : changes.status();
    }

    public static PaymentSyncResult unchanged(PaymentOrderView order) {
        return new PaymentSyncResult(order, PaymentResponseUpdate.unchanged());
    }
}
