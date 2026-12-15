package com.miroir.infrastructure.mongo.returns;

import static com.miroir.domain.shared.DomainViolation.*;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.returns.*;
import com.miroir.domain.returns.ReturnPolicy;
import com.miroir.domain.returns.model.*;
import com.miroir.domain.returns.repository.ReturnRepository;
import com.miroir.domain.shared.Money;

import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.*;

import java.time.Instant;
import java.util.*;

public final class MongoReturnRepository
        implements ReturnRepository, ReturnDetailsPort, ReturnQueries {
    private final MongoTemplate mongo;

    public MongoReturnRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    private static Query byId(String id) {
        return Query.query(Criteria.where("id").is(id));
    }

    public Optional<ReturnRequest> findById(String id) {
        var row =
                mongo.findOne(
                        Query.query(Criteria.where("businessId").is(id)), ReturnDocument.class);
        if (row == null) return Optional.empty();
        return Optional.of(
                new ReturnRequest(
                        new ReturnRequest.State(
                                id,
                                str(row.orderId()),
                                str(row.userId()),
                                str(row.shopId()),
                                str(row.status()),
                                row.returnInstructions(),
                                row.createdAt(),
                                row.updatedAt(),
                                row.inventoryRestockedAt(),
                                new Money(row.refundAmount() == null ? 0 : row.refundAmount()),
                                row.items() == null
                                        ? List.of()
                                        : row.items().stream()
                                                .map(
                                                        i ->
                                                                new ReturnLine(
                                                                        str(i.productId()),
                                                                        str(i.variantId()),
                                                                        i.quantity() == null
                                                                                ? 0
                                                                                : i.quantity(),
                                                                        new Money(
                                                                                i.lineTotal()
                                                                                                == null
                                                                                        ? 0
                                                                                        : i
                                                                                                .lineTotal())))
                                                .toList())));
    }

    public void save(ReturnRequest root) {
        var filter =
                byId(root.id()).addCriteria(Criteria.where("status").is(root.original().status()));
        var update =
                new Update()
                        .set("status", root.status())
                        .set("updatedAt", Date.from(root.updatedAt()));
        if (root.instructionsChanged()) update.set("returnInstructions", root.instructions());
        if (root.needsRestock()) {
            update.set("inventoryRestockedAt", Date.from(root.restockedAt()));
            filter.addCriteria(Criteria.where("inventoryRestockedAt").is(null));
        }
        if (!root.events().isEmpty())
            update.push("history").each(ReturnDocuments.events(root).toArray());
        require(
                mongo.updateFirst(filter, update, "order_returns").getModifiedCount() > 0,
                Kind.CONFLICT,
                "Return state changed; reload and try again.");
    }

    public Map<String, Object> insert(ReturnRequest root, ReturnPlacement placement) {
        var order = order(root.original().orderId(), root.original().userId()).orElse(null);
        require(order != null, Kind.NOT_FOUND, "Order was not found.");
        long previous = order.updatedAt() == null ? 0 : order.updatedAt().toEpochMilli();
        var touch = new Date(Math.max(System.currentTimeMillis(), previous + 1));
        var touched =
                mongo.updateFirst(
                        byId(order.id())
                                .addCriteria(
                                        Criteria.where("orderStatus")
                                                .is("delivered")
                                                .and("paymentStatus")
                                                .is("paid")),
                        new Update().set("updatedAt", touch),
                        "orders");
        require(
                touched.getModifiedCount() > 0,
                Kind.CONFLICT,
                "Only delivered and paid orders can be returned.");
        var reserved = reservedQuantities(order.id());
        var selections = new ArrayList<ReturnDraft.Selection>();
        for (var item : root.original().lines()) {
            var original =
                    order.items().stream()
                            .filter(i -> item.variantId().equals(i.variantId()))
                            .findFirst()
                            .orElse(null);
            long used = reserved.getOrDefault(item.variantId(), 0L);
            selections.add(
                    new ReturnDraft.Selection(
                            item.variantId(),
                            item.quantity(),
                            used,
                            original == null ? 0 : original.quantity(),
                            original != null));
            if (original != null) {
                require(
                        item.productId().equals(original.productId()),
                        Kind.CONFLICT,
                        "Return allocation changed; reload and try again.");
                long amount =
                        Math.multiplyExact(original.priceAmount(), item.quantity())
                                - ReturnPolicy.discount(
                                        order.discount(),
                                        original.purchased(),
                                        item.quantity(),
                                        used);
                require(
                        amount == item.refund().amount(),
                        Kind.CONFLICT,
                        "Return allocation changed; reload and try again.");
            }
        }
        ReturnRequest.validateAllocation(selections);
        ReturnRequest.validateOrder(
                order.orderStatus(), order.paymentStatus(), order.deliveredAt(), Instant.now());
        var document = ReturnDocuments.placement(root, placement);
        mongo.insert(document, "order_returns");
        return new LinkedHashMap<>(document);
    }

    public void apply(String id, ReturnDetails detail) {
        var update = new Update();
        ReturnDocuments.metadata(detail).forEach(update::set);
        mongo.updateFirst(byId(id), update, "order_returns");
    }

    public Optional<ReturnOrderSnapshot> order(String id, String userId) {
        var row =
                mongo.findOne(
                        byId(id).addCriteria(Criteria.where("userId").is(userId)),
                        Document.class,
                        "orders");
        return Optional.ofNullable(row).map(ReturnDocuments::order);
    }

    public Map<String, Long> reservedQuantities(String orderId) {
        var reserved = new HashMap<String, Long>();
        var query =
                Query.query(
                        Criteria.where("orderId")
                                .is(orderId)
                                .and("status")
                                .in(ReturnRequest.RESERVING_STATUSES));
        for (var prior : mongo.find(query, ReturnDocument.class)) {
            if (prior.items() != null)
                for (var item : prior.items())
                    reserved.merge(
                            str(item.variantId()),
                            item.quantity() == null ? 0 : item.quantity(),
                            Long::sum);
        }
        return reserved;
    }

    private record StoredCase(
            String id,
            String orderId,
            String orderCode,
            String userId,
            String shopId,
            String status,
            String instructions,
            String disputeId,
            Number refundAmount,
            Instant createdAt,
            Document document)
            implements ReturnQueries.Case {}

    public Optional<ReturnQueries.Case> find(String id) {
        var row = mongo.findOne(byId(id), Document.class, "order_returns");
        if (row == null) return Optional.empty();
        return Optional.of(
                new StoredCase(
                        text(row, "id"),
                        text(row, "orderId"),
                        row.getString("orderCode"),
                        text(row, "userId"),
                        text(row, "shopId"),
                        text(row, "status"),
                        row.getString("returnInstructions"),
                        row.getString("disputeId"),
                        row.get("refundAmount") instanceof Number n ? n : null,
                        ReturnDocuments.instant(row.get("createdAt")),
                        row));
    }

    public String shopOwner(String shopId) {
        var row = mongo.findOne(byId(shopId), Document.class, "shops");
        return row == null ? null : text(row, "ownerId");
    }

    public Map<String, Object> presentation(ReturnQueries.Case request) {
        return new LinkedHashMap<>(((StoredCase) request).document());
    }

    public Map<String, Object> changedPresentation(
            ReturnQueries.Case before, ReturnRequest root, ReturnDetails detail) {
        var result = presentation(before);
        result.put("status", root.status());
        // These endpoints historically echo only selected changes, rather than reloading the
        // document.
        if (detail instanceof ReturnDetails.AdminDecision) return result;
        if (detail instanceof ReturnDetails.Receipt) {
            result.put("inventoryRestockedAt", Date.from(root.restockedAt()));
            return result;
        }
        result.putAll(ReturnDocuments.metadata(detail));
        result.put("updatedAt", Date.from(root.updatedAt()));
        if (detail instanceof ReturnDetails.Decision d && d.approved())
            result.put("returnInstructions", root.instructions());
        return result;
    }

    public List<Map<String, Object>> list(String userId, String shopId, String status) {
        var query =
                Query.query(
                                Criteria.where(shopId == null ? "userId" : "shopId")
                                        .is(shopId == null ? userId : shopId))
                        .with(Sort.by(Sort.Direction.DESC, "updatedAt"));
        if (shopId != null && !status.isBlank())
            query.addCriteria(Criteria.where("status").is(status));
        return mongo.find(query, Document.class, "order_returns").stream()
                .<Map<String, Object>>map(LinkedHashMap::new)
                .toList();
    }
}
