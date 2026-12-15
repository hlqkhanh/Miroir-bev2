package com.miroir.domain.returns.model;

import java.time.Instant;
import java.util.List;

public record ReturnDraft(
        String id,
        String orderId,
        String userId,
        String shopId,
        String orderStatus,
        String paymentStatus,
        Instant deliveredAt,
        String reason,
        int imageCount,
        String bankName,
        String accountNumber,
        String accountHolder,
        List<ReturnLine> lines,
        List<Selection> selections,
        Instant now) {
    public record Selection(
            String variantId, long quantity, long reserved, long ordered, boolean exists) {}

    public ReturnDraft {
        lines = List.copyOf(lines);
        selections = List.copyOf(selections);
    }
}
