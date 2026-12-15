package com.miroir.application.commerce;

import com.miroir.application.media.EvidenceImage;

import java.time.Instant;
import java.util.Map;

public interface OrderEvidencePort {
    record PaymentProof(EvidenceImage image, String uploadedBy, Instant uploadedAt) {}

    record RefundProof(String note, EvidenceImage proof, String handledBy, Instant refundedAt) {}

    /** The returned map is the final API projection, never input to business rules. */
    Map<String, Object> paymentProof(String orderId, PaymentProof evidence);

    Map<String, Object> refundProof(String orderId, RefundProof evidence);

    void requestBillingSync(String orderId, Instant at);
}
