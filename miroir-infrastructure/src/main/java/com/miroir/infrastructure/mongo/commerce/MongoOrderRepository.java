package com.miroir.infrastructure.mongo.commerce;

import static com.miroir.domain.shared.DomainViolation.*;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.CatalogCacheOutboxPort;
import com.miroir.application.commerce.OrderViewPort;
import com.miroir.domain.commerce.model.*;
import com.miroir.domain.commerce.repository.OrderRepository;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.Instant;
import java.util.*;

/** Updates managed fields only: snapshots, BSON identity and unknown legacy fields survive. */
public final class MongoOrderRepository
        implements OrderRepository,
                OrderViewPort,
                com.miroir.application.commerce.OrderCreationPort {
    private final MongoTemplate mongo;
    private final CatalogCacheOutboxPort outbox;

    public MongoOrderRepository(MongoTemplate mongo) {
        this(mongo, CatalogCacheOutboxPort.disabled());
    }

    public MongoOrderRepository(MongoTemplate mongo, CatalogCacheOutboxPort outbox) {
        this.mongo = mongo;
        this.outbox = outbox == null ? CatalogCacheOutboxPort.disabled() : outbox;
    }

    private Instant instant(Object x) {
        return x instanceof Date d ? d.toInstant() : null;
    }

    private Object date(Instant x) {
        return x == null ? null : Date.from(x);
    }

    public Optional<Order> findById(String id) {
        var stored =
                mongo.findOne(
                        Query.query(Criteria.where("businessId").is(id)), OrderDocument.class);
        if (stored == null) return Optional.empty();
        return Optional.of(
                new Order(
                        new Order.State(
                                id,
                                str(stored.userId()),
                                str(stored.shopId()),
                                str(stored.orderCode()),
                                OrderStatus.from(str(stored.orderStatus())),
                                PaymentStatus.from(str(stored.paymentStatus())),
                                str(stored.paymentMethod()),
                                stored.previousStatusBeforeCancelRequest() == null
                                        ? null
                                        : OrderStatus.from(
                                                stored.previousStatusBeforeCancelRequest()),
                                stored.expiresAt(),
                                stored.paymentDueAt(),
                                stored.transferReportedAt(),
                                stored.inventoryRestockedAt(),
                                stored.lines().stream()
                                        .map(
                                                line ->
                                                        new OrderLine(
                                                                str(line.productId()),
                                                                str(line.variantId()),
                                                                line.quantity() == null
                                                                        ? 0
                                                                        : line.quantity()))
                                        .toList(),
                                stored.discount() != null
                                        && "welcome".equals(stored.discount().type()))));
    }

    private Map<String, Object> patch(Order o) {
        Map<String, Object> p = m();
        for (var f : o.changes()) {
            Object v =
                    switch (f) {
                        case STATUS -> o.status().wire();
                        case PAYMENT -> o.payment().wire();
                        case PREVIOUS -> o.previous() == null ? null : o.previous().wire();
                        case UPDATED -> date(o.updatedAt());
                        case CONFIRMED -> date(o.confirmedAt());
                        case DUE -> date(o.dueAt());
                        case DELIVERED -> date(o.deliveredAt());
                        case BILLING_SYNC -> date(o.billingAt());
                        case REFUND_PENDING -> date(o.refundAt());
                        case EXPIRES -> date(o.expiresAt());
                        case TRANSFER_REPORTED -> date(o.transferAt());
                        case REJECTION -> o.rejectionReason();
                        case PAID -> date(o.paidAt());
                        case RESTOCKED -> date(o.restockedAt());
                    };
            p.put(f.wire(), v);
        }
        return p;
    }

    public void save(Order o) {
        var p = patch(o);
        if (p.isEmpty()) return;
        var filter =
                Criteria.where("businessId")
                        .is(o.id())
                        .and("orderStatus")
                        .is(o.original().status().wire())
                        .and("paymentStatus")
                        .is(o.original().payment().wire());
        if (o.changes().contains(Order.Field.RESTOCKED))
            filter.and("inventoryRestockedAt").is(o.original().inventoryRestockedAt());
        var update = new Update();
        p.forEach(update::set);
        if (!o.events().isEmpty())
            update.push("statusHistory")
                    .each(
                            o.events().stream()
                                    .map(
                                            event ->
                                                    new org.bson.Document(
                                                                    "status", event.status().wire())
                                                            .append("actorType", event.actorType())
                                                            .append("actorId", event.actorId())
                                                            .append("note", event.note())
                                                            .append(
                                                                    "createdAt",
                                                                    date(event.createdAt())))
                                    .toArray());
        require(
                mongo.updateFirst(Query.query(filter), update, OrderDocument.class)
                                .getModifiedCount()
                        > 0,
                Kind.CONFLICT,
                o.changes().contains(Order.Field.PAYMENT)
                                && !o.changes().contains(Order.Field.STATUS)
                        ? "Payment state changed; reload the order and try again."
                        : "Order state changed; reload the order and try again.");
        outbox.recordInvalidation("orders", o.id(), o.updatedAt());
    }

    public Map<String, Object> changedView(OrderViewPort.View original, Order changed) {
        var response = presentation(original);
        response.putAll(patch(changed));
        return response;
    }

    private record StoredView(
            String id, String userId, String shopId, String orderCode, org.bson.Document document)
            implements OrderViewPort.View {}

    public Optional<OrderViewPort.View> find(String id, String userId, String shopId) {
        var query = Query.query(Criteria.where("id").is(id));
        if (shopId != null) query.addCriteria(Criteria.where("shopId").is(shopId));
        else query.addCriteria(Criteria.where("userId").is(userId));
        var row = mongo.findOne(query, org.bson.Document.class, "orders");
        return row == null
                ? Optional.empty()
                : Optional.of(
                        new StoredView(
                                text(row, "id"),
                                text(row, "userId"),
                                text(row, "shopId"),
                                row.getString("orderCode"),
                                row));
    }

    public String shopOwner(String shopId) {
        var row =
                mongo.findOne(
                        Query.query(Criteria.where("id").is(shopId)),
                        org.bson.Document.class,
                        "shops");
        return text(Objects.requireNonNull(row), "ownerId");
    }

    public List<Map<String, Object>> list(
            String userId,
            String shopId,
            com.miroir.application.commerce.query.OrderFilterQuery filter) {
        var query =
                Query.query(
                                Criteria.where(shopId == null ? "userId" : "shopId")
                                        .is(shopId == null ? userId : shopId))
                        .with(
                                org.springframework.data.domain.Sort.by(
                                        org.springframework.data.domain.Sort.Direction.DESC,
                                        "createdAt"));
        if (!str(filter.status()).isBlank())
            query.addCriteria(Criteria.where("orderStatus").is(filter.status()));
        if (!str(filter.paymentStatus()).isBlank())
            query.addCriteria(Criteria.where("paymentStatus").is(filter.paymentStatus()));
        return mongo.find(query, org.bson.Document.class, "orders").stream()
                .<Map<String, Object>>map(LinkedHashMap::new)
                .toList();
    }

    public Map<String, Object> presentation(OrderViewPort.View original) {
        return new LinkedHashMap<>(((StoredView) original).document());
    }

    public Map<String, Object> insert(
            Order order, com.miroir.application.commerce.OrderPlacementSnapshot snapshot) {
        var draft = order.placement();
        var shop = snapshot.shop();
        var billing = snapshot.billing();
        var rate = snapshot.shipping();
        var discount = snapshot.discount();
        var lines = new ArrayList<Map<String, Object>>();
        for (var line : draft.lines()) {
            var stored =
                    snapshot.items().stream()
                            .filter(
                                    item ->
                                            Objects.equals(item.productId(), line.productId())
                                                    && Objects.equals(
                                                            item.variantId(), line.variantId()))
                            .findFirst()
                            .orElse(null);
            var item =
                    stored == null
                            ? m()
                            : m(
                                    "name",
                                    stored.name(),
                                    "imageUrl",
                                    stored.imageUrl(),
                                    "sku",
                                    stored.sku(),
                                    "color",
                                    stored.color(),
                                    "size",
                                    stored.size(),
                                    "unitPrice",
                                    stored.unitPrice());
            item.putAll(
                    m(
                            "productId",
                            line.productId(),
                            "variantId",
                            line.variantId(),
                            "quantity",
                            line.quantity(),
                            "lineTotal",
                            line.lineTotal().amount()));
            if (!item.containsKey("unitPrice")) item.put("unitPrice", line.unitPrice().amount());
            lines.add(item);
        }
        Map<String, Object> welcome =
                discount == null
                        ? null
                        : m(
                                "type",
                                "welcome",
                                "percent",
                                50,
                                "shopId",
                                discount.shopId(),
                                "productId",
                                discount.productId(),
                                "variantId",
                                discount.variantId(),
                                "productName",
                                discount.productName(),
                                "quantity",
                                1,
                                "unitPrice",
                                discount.unitPrice().amount(),
                                "amount",
                                discount.amount().amount());
        var account = shop.bankAccount();
        var bank = m();
        for (var field : account.storedFields())
            bank.put(
                    field.key(),
                    switch (field) {
                        case BANK_NAME -> account.bankName();
                        case ACCOUNT_HOLDER -> account.accountHolder();
                        case ACCOUNT_NUMBER -> account.accountNumber();
                        case QR_IMAGE_URL -> account.qrImageUrl();
                        case QR_IMAGE_PUBLIC_ID -> account.qrImagePublicId();
                    });
        Number commission =
                billing == null ? (Number) Double.valueOf(0) : billing.effectiveCommissionRate();
        var at = date(snapshot.placedAt());
        var document =
                m(
                        "id",
                        order.id(),
                        "orderCode",
                        order.original().code(),
                        "transferContent",
                        order.original().code(),
                        "checkoutIdempotencyKey",
                        snapshot.idempotencyKey(),
                        "userId",
                        order.original().userId(),
                        "shopId",
                        shop.id(),
                        "ownerIdSnapshot",
                        shop.ownerId(),
                        "billingCycleIdSnapshot",
                        billing == null ? null : billing.cycleId(),
                        "commissionRateSnapshot",
                        commission,
                        "shopSnapshot",
                        m("id", shop.id(), "name", shop.name(), "logoUrl", shop.logoUrl()),
                        "recipient",
                        com.miroir.infrastructure.shipping.RecipientDocuments.order(
                                snapshot.recipient()),
                        "items",
                        lines,
                        "subtotal",
                        draft.subtotal().amount(),
                        "shippingFee",
                        draft.shippingFee().amount(),
                        "shippingProvider",
                        rate.provider(),
                        "shippingServiceId",
                        rate.serviceId(),
                        "shippingServiceName",
                        rate.serviceName(),
                        "total",
                        draft.total().amount(),
                        "paymentMethod",
                        draft.paymentMethod(),
                        "paymentStatus",
                        order.payment().wire(),
                        "paymentSnapshot",
                        "cash".equals(draft.paymentMethod()) ? null : bank,
                        "orderStatus",
                        order.status().wire(),
                        "previousStatusBeforeCancelRequest",
                        null,
                        "statusHistory",
                        List.of(
                                m(
                                        "status",
                                        order.status().wire(),
                                        "actorType",
                                        "customer",
                                        "actorId",
                                        order.original().userId(),
                                        "note",
                                        "Order placed",
                                        "createdAt",
                                        at)),
                        "expiresAt",
                        date(order.expiresAt()),
                        "paymentDueAt",
                        null,
                        "transferReportedAt",
                        null,
                        "paymentProof",
                        null,
                        "refund",
                        null,
                        "inventoryRestockedAt",
                        null,
                        "createdAt",
                        date(order.updatedAt()),
                        "updatedAt",
                        date(order.updatedAt()),
                        "discount",
                        welcome,
                        "discountAmount",
                        draft.discount().amount());
        var stored = mongo.insert(new org.bson.Document(document), "orders");
        document.put("_id", stored.get("_id"));
        outbox.recordInvalidation("orders", order.id(), order.updatedAt());
        return document;
    }
}
