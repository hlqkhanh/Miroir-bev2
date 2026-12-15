package com.miroir.application.returns;

import com.miroir.domain.returns.model.Dispute;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Known business fields are typed; maps are final API projections only. */
public interface DisputeQueries {
    interface Case {
        String id();

        String orderId();

        String orderCode();

        String userId();

        String shopId();

        String status();
    }

    record RefundOrder(
            String id, String orderCode, String shopId, String paymentStatus, Instant pendingAt) {}

    Optional<Case> find(String id);

    Optional<RefundOrder> refundOrder(String id, String userId);

    boolean activeRefundDispute(String orderId);

    String shopOwner(String shopId);

    Map<String, Object> presentation(Case dispute);

    Map<String, Object> replyPresentation(Case before, Dispute.Message message, String status);

    List<Map<String, Object>> list(
            String role, String actorId, String shopId, String status, String orderCode);
}
