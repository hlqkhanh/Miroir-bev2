package com.miroir.application.returns;

import com.miroir.application.media.EvidenceImage;

import java.time.Instant;
import java.util.List;

public record ReturnPlacement(
        String orderCode,
        String paymentStatus,
        Instant deliveredAt,
        String shopName,
        List<Item> items,
        String reason,
        String reasonCode,
        List<EvidenceImage> attachments,
        RefundAccount refundAccount) {
    public ReturnPlacement {
        items = List.copyOf(items);
        attachments = List.copyOf(attachments);
    }

    public record Item(
            String productId,
            String variantId,
            String name,
            String imageUrl,
            String sku,
            String color,
            String size,
            long quantity,
            Number unitPrice,
            long lineTotal) {}

    public record RefundAccount(String bankName, String accountNumber, String accountHolder) {}
}
