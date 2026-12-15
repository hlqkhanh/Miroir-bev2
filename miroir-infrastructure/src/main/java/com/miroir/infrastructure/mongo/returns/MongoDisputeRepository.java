package com.miroir.infrastructure.mongo.returns;

import static com.miroir.domain.shared.DomainViolation.*;

import com.miroir.application.returns.*;
import com.miroir.domain.returns.model.Dispute;
import com.miroir.domain.returns.repository.DisputeRepository;

import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.*;

import java.time.Instant;
import java.util.*;

/** Typed aggregate persistence; BSON maps are confined to compatibility projections. */
public final class MongoDisputeRepository
        implements DisputeRepository, DisputeCreationPort, DisputeQueries {
    private final MongoTemplate mongo;

    public MongoDisputeRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static Instant instant(Object value) {
        return value instanceof Date d ? d.toInstant() : null;
    }

    private static Query byId(String id) {
        return Query.query(Criteria.where("id").is(id));
    }

    public Optional<Dispute> findById(String id) {
        var row =
                mongo.findOne(
                        Query.query(Criteria.where("businessId").is(id)), DisputeDocument.class);
        return row == null
                ? Optional.empty()
                : Optional.of(
                        new Dispute(
                                new Dispute.State(
                                        id,
                                        text(row.orderId()),
                                        text(row.userId()),
                                        text(row.shopId()),
                                        text(row.type()),
                                        text(row.status()),
                                        row.createdAt(),
                                        row.updatedAt())));
    }

    private Document message(Dispute.Message entry) {
        return new Document("id", entry.id())
                .append("actorType", entry.actorType())
                .append("actorId", entry.actorId())
                .append("message", entry.text())
                .append("attachments", attachments(entry.attachments()))
                .append("createdAt", Date.from(entry.createdAt()));
    }

    private List<Document> attachments(List<Dispute.Attachment> images) {
        return images.stream()
                .map(a -> new Document("imageUrl", a.imageUrl()).append("publicId", a.publicId()))
                .toList();
    }

    public void save(Dispute root) {
        var update =
                new Update()
                        .set("status", root.status())
                        .set("updatedAt", Date.from(root.updatedAt()));
        if (root.resolution() != null) {
            var r = root.resolution();
            update.set(
                    "resolution",
                    new Document("text", r.text())
                            .append("adminId", r.adminId())
                            .append("createdAt", Date.from(r.createdAt())));
        }
        if (!root.messages().isEmpty())
            update.push("messages").each(root.messages().stream().map(this::message).toArray());
        var result =
                mongo.updateFirst(
                        byId(root.id())
                                .addCriteria(Criteria.where("status").is(root.original().status())),
                        update,
                        "order_disputes");
        require(
                result.getMatchedCount() > 0
                        || mongo.exists(
                                byId(root.id())
                                        .addCriteria(
                                                Criteria.where("status")
                                                        .is(root.status())
                                                        .and("updatedAt")
                                                        .is(Date.from(root.updatedAt()))),
                                "order_disputes"),
                Kind.CONFLICT,
                "Dispute state changed; reload and try again.");
    }

    public void checkRefundOrder(String orderId, String userId, Instant now) {
        var order =
                mongo.findOne(
                        byId(orderId).addCriteria(Criteria.where("userId").is(userId)),
                        Document.class,
                        "orders");
        require(order != null, Kind.NOT_FOUND, "Order was not found.");
        Dispute.requireRefundEligible(
                text(order.get("paymentStatus")),
                instant(order.getOrDefault("refundPendingAt", order.get("updatedAt"))),
                now);
        long prior = order.get("updatedAt") instanceof Date d ? d.getTime() : 0;
        // A shared order write serializes competing case creation inside the Mongo transaction.
        mongo.updateFirst(
                byId(orderId),
                new Update().set("updatedAt", new Date(Math.max(now.toEpochMilli(), prior + 1))),
                "orders");
        require(
                !activeRefundDispute(orderId),
                Kind.CONFLICT,
                "An active refund dispute already exists for this order.");
    }

    public Map<String, Object> insert(Dispute root, DisputePlacement placement) {
        var s = root.original();
        var row =
                new Document("id", s.id())
                        .append("orderId", s.orderId())
                        .append("orderCode", placement.orderCode())
                        .append("userId", s.userId())
                        .append("shopId", s.shopId())
                        .append("type", s.type())
                        .append("status", s.status())
                        .append("messages", root.messages().stream().map(this::message).toList())
                        .append("attachments", attachments(placement.attachments()))
                        .append("resolution", null)
                        .append("createdAt", Date.from(s.createdAt()))
                        .append("updatedAt", Date.from(s.updatedAt()));
        if (placement.returnId() != null) row.append("returnId", placement.returnId());
        mongo.insert(row, "order_disputes");
        return new LinkedHashMap<>(row);
    }

    private record StoredCase(
            String id,
            String orderId,
            String orderCode,
            String userId,
            String shopId,
            String status,
            Document document)
            implements DisputeQueries.Case {}

    private StoredCase caseView(Document row) {
        return new StoredCase(
                text(row.get("id")),
                text(row.get("orderId")),
                row.getString("orderCode"),
                text(row.get("userId")),
                text(row.get("shopId")),
                text(row.get("status")),
                row);
    }

    public Optional<DisputeQueries.Case> find(String id) {
        return Optional.ofNullable(mongo.findOne(byId(id), Document.class, "order_disputes"))
                .map(this::caseView);
    }

    public Optional<RefundOrder> refundOrder(String id, String userId) {
        var row =
                mongo.findOne(
                        byId(id).addCriteria(Criteria.where("userId").is(userId)),
                        Document.class,
                        "orders");
        return row == null
                ? Optional.empty()
                : Optional.of(
                        new RefundOrder(
                                id,
                                row.getString("orderCode"),
                                text(row.get("shopId")),
                                text(row.get("paymentStatus")),
                                instant(
                                        row.getOrDefault(
                                                "refundPendingAt", row.get("updatedAt")))));
    }

    public boolean activeRefundDispute(String orderId) {
        return mongo.exists(
                Query.query(
                        Criteria.where("orderId")
                                .is(orderId)
                                .and("type")
                                .is("refund_not_received")
                                .and("status")
                                .in("open", "shop_responded", "under_review")),
                "order_disputes");
    }

    public String shopOwner(String shopId) {
        var row = mongo.findOne(byId(shopId), Document.class, "shops");
        return row == null ? null : text(row.get("ownerId"));
    }

    public Map<String, Object> presentation(DisputeQueries.Case dispute) {
        return new LinkedHashMap<>(((StoredCase) dispute).document());
    }

    public Map<String, Object> replyPresentation(
            DisputeQueries.Case before, Dispute.Message entry, String status) {
        var result = presentation(before);
        var messages = new ArrayList<Object>();
        if (result.get("messages") instanceof List<?> previous) messages.addAll(previous);
        messages.add(message(entry));
        result.put("status", status);
        result.put("messages", messages);
        result.put("updatedAt", Date.from(entry.createdAt()));
        return result;
    }

    public List<Map<String, Object>> list(
            String role, String actorId, String shopId, String status, String orderCode) {
        var query = new Query().with(Sort.by(Sort.Direction.DESC, "updatedAt"));
        if ("customer".equals(role)) query.addCriteria(Criteria.where("userId").is(actorId));
        else if ("shop".equals(role)) query.addCriteria(Criteria.where("shopId").is(shopId));
        else {
            if (!status.isBlank()) query.addCriteria(Criteria.where("status").is(status));
            if (orderCode != null) query.addCriteria(Criteria.where("orderCode").is(orderCode));
        }
        return mongo.find(query, Document.class, "order_disputes").stream()
                .map(
                        row -> {
                            Map<String, Object> response = new LinkedHashMap<>(row);
                            if ("admin".equals(role)) {
                                response.put(
                                        "orderSnapshot",
                                        mongo.findOne(
                                                byId(text(row.get("orderId"))),
                                                Document.class,
                                                "orders"));
                                response.put(
                                        "returnSnapshot",
                                        row.get("returnId") == null
                                                ? null
                                                : mongo.findOne(
                                                        byId(text(row.get("returnId"))),
                                                        Document.class,
                                                        "order_returns"));
                            }
                            return response;
                        })
                .toList();
    }
}
