package com.miroir.application.returns;

import com.miroir.domain.returns.model.ReturnRequest;

import java.time.Instant;
import java.util.*;

public interface ReturnQueries {
    interface Case {
        String id();

        String orderId();

        String orderCode();

        String userId();

        String shopId();

        String status();

        String instructions();

        String disputeId();

        Number refundAmount();

        Instant createdAt();
    }

    Optional<Case> find(String id);

    Optional<ReturnOrderSnapshot> order(String id, String userId);

    Map<String, Long> reservedQuantities(String orderId);

    String shopOwner(String shopId);

    Map<String, Object> presentation(Case request);

    Map<String, Object> changedPresentation(Case before, ReturnRequest root, ReturnDetails details);

    List<Map<String, Object>> list(String userId, String shopId, String status);
}
