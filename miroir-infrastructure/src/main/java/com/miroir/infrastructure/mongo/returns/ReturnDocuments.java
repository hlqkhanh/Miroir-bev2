package com.miroir.infrastructure.mongo.returns;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.media.EvidenceImage;
import com.miroir.application.returns.*;
import com.miroir.domain.returns.ReturnPolicy;
import com.miroir.domain.returns.model.ReturnRequest;

import org.bson.Document;

import java.time.Instant;
import java.util.*;

/** BSON shape compatibility stays here, outside the business workflows. */
final class ReturnDocuments {
    private ReturnDocuments() {}

    static Instant instant(Object value) {
        return value instanceof Date d ? d.toInstant() : null;
    }

    private static Date date(Instant value) {
        return value == null ? null : Date.from(value);
    }

    private static String nullable(Object value) {
        return value == null ? null : str(value);
    }

    private static Number numeric(Object value) {
        return value == null ? null : value instanceof Number n ? n : number(value);
    }

    static ReturnOrderSnapshot order(Document row) {
        var delivered = instant(row.get("deliveredAt"));
        if (delivered == null)
            for (var event : docs(row.get("statusHistory"))) {
                if ("delivered".equals(event.get("status"))
                        && event.get("createdAt") instanceof Date d) {
                    delivered = d.toInstant();
                    break;
                }
            }
        var discount = obj(row.get("discount"));
        var offer =
                new ReturnPolicy.Discount(
                        nullable(discount.get("type")),
                        nullable(discount.get("productId")),
                        nullable(discount.get("variantId")),
                        number(discount.get("amount")));
        var items =
                docs(row.get("items")).stream()
                        .map(
                                i ->
                                        new ReturnOrderSnapshot.Item(
                                                nullable(i.get("productId")),
                                                nullable(i.get("variantId")),
                                                nullable(i.get("name")),
                                                nullable(i.getOrDefault("imageUrl", "")),
                                                nullable(i.get("sku")),
                                                nullable(i.getOrDefault("color", "")),
                                                nullable(i.getOrDefault("size", "")),
                                                number(i.get("quantity")),
                                                numeric(i.get("unitPrice"))))
                        .toList();
        return new ReturnOrderSnapshot(
                text(row, "id"),
                nullable(row.get("orderCode")),
                text(row, "userId"),
                nullable(row.get("shopId")),
                text(row, "orderStatus"),
                text(row, "paymentStatus"),
                delivered,
                instant(row.get("updatedAt")),
                nullable(obj(row.get("shopSnapshot")).getOrDefault("name", "")),
                items,
                offer);
    }

    static Document image(EvidenceImage image) {
        return image == null
                ? null
                : new Document("imageUrl", image.imageUrl()).append("publicId", image.publicId());
    }

    static List<Document> events(ReturnRequest root) {
        return root.events().stream()
                .map(
                        e ->
                                new Document("status", e.status())
                                        .append("actorType", e.actorType())
                                        .append("actorId", e.actorId())
                                        .append("note", e.note())
                                        .append("createdAt", date(e.createdAt())))
                .toList();
    }

    static Document metadata(ReturnDetails detail) {
        return switch (detail) {
            case ReturnDetails.Decision d ->
                    new Document(
                            "decision",
                            new Document("approved", d.approved())
                                    .append("reason", d.reason())
                                    .append("decidedBy", d.decidedBy())
                                    .append("decidedAt", date(d.decidedAt())));
            case ReturnDetails.Shipment s ->
                    new Document(
                            "shipment",
                            new Document("trackingCode", s.trackingCode())
                                    .append(
                                            "attachments",
                                            s.attachments().stream()
                                                    .map(ReturnDocuments::image)
                                                    .toList())
                                    .append("submittedAt", date(s.submittedAt())));
            case ReturnDetails.Receipt r ->
                    new Document(
                            "receipt",
                            new Document("receivedBy", r.receivedBy())
                                    .append("receivedAt", date(r.receivedAt())));
            case ReturnDetails.Refund r ->
                    new Document(
                            "refund",
                            new Document("amount", r.amount())
                                    .append("note", r.note())
                                    .append("proof", image(r.proof()))
                                    .append("refundedBy", r.refundedBy())
                                    .append("refundedAt", date(r.refundedAt())));
            case ReturnDetails.Escalation e -> new Document("disputeId", e.disputeId());
            case ReturnDetails.AdminDecision d ->
                    new Document(
                            "adminDecision",
                            new Document("approved", d.approved())
                                    .append("reason", d.reason())
                                    .append("adminId", d.adminId())
                                    .append("decidedAt", date(d.decidedAt())));
        };
    }

    static Document placement(ReturnRequest root, ReturnPlacement snapshot) {
        var s = root.original();
        var items =
                s.lines().stream()
                        .map(
                                line -> {
                                    var item =
                                            snapshot.items().stream()
                                                    .filter(
                                                            i ->
                                                                    line.productId()
                                                                                    .equals(
                                                                                            i
                                                                                                    .productId())
                                                                            && line.variantId()
                                                                                    .equals(
                                                                                            i
                                                                                                    .variantId()))
                                                    .findFirst()
                                                    .orElseThrow();
                                    return new Document("variantId", line.variantId())
                                            .append("productId", line.productId())
                                            .append("name", item.name())
                                            .append("imageUrl", item.imageUrl())
                                            .append("sku", item.sku())
                                            .append("color", item.color())
                                            .append("size", item.size())
                                            .append("quantity", line.quantity())
                                            .append("unitPrice", item.unitPrice())
                                            .append("lineTotal", line.refund().amount());
                                })
                        .toList();
        var bank = snapshot.refundAccount();
        return new Document("id", s.id())
                .append("orderId", s.orderId())
                .append("orderCode", snapshot.orderCode())
                .append("userId", s.userId())
                .append("shopId", s.shopId())
                .append(
                        "orderSnapshot",
                        new Document("paymentStatus", snapshot.paymentStatus())
                                .append("deliveredAt", date(snapshot.deliveredAt()))
                                .append("shopName", snapshot.shopName()))
                .append("items", items)
                .append("reason", snapshot.reason())
                .append("reasonCode", snapshot.reasonCode())
                .append(
                        "attachments",
                        snapshot.attachments().stream().map(ReturnDocuments::image).toList())
                .append(
                        "refundAccount",
                        new Document("bankName", bank.bankName())
                                .append("accountNumber", bank.accountNumber())
                                .append("accountHolder", bank.accountHolder()))
                .append("refundAmount", s.refundAmount().amount())
                .append("status", root.status())
                .append("returnInstructions", null)
                .append("shipment", null)
                .append("receipt", null)
                .append("refund", null)
                .append("disputeId", null)
                .append("inventoryRestockedAt", null)
                .append("history", events(root))
                .append("createdAt", date(s.createdAt()))
                .append("updatedAt", date(root.updatedAt()));
    }
}
