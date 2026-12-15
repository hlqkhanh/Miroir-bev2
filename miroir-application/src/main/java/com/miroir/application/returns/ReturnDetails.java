package com.miroir.application.returns;

import com.miroir.application.media.EvidenceImage;

import java.time.Instant;
import java.util.List;

/**
 * Metadata specific to a successful return operation; state transitions belong to the aggregate.
 */
public sealed interface ReturnDetails {
    record Decision(boolean approved, String reason, String decidedBy, Instant decidedAt)
            implements ReturnDetails {}

    record Shipment(String trackingCode, List<EvidenceImage> attachments, Instant submittedAt)
            implements ReturnDetails {
        public Shipment {
            attachments = List.copyOf(attachments);
        }
    }

    record Receipt(String receivedBy, Instant receivedAt) implements ReturnDetails {}

    record Refund(
            Number amount, String note, EvidenceImage proof, String refundedBy, Instant refundedAt)
            implements ReturnDetails {}

    record Escalation(String disputeId) implements ReturnDetails {}

    record AdminDecision(boolean approved, String reason, String adminId, Instant decidedAt)
            implements ReturnDetails {}
}
