package com.miroir.infrastructure.mongo.commerce;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.catalog.CatalogSupport;
import com.miroir.application.commerce.CartReadPort;
import com.miroir.application.commerce.CartView;
import com.miroir.domain.commerce.model.CartLine;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** Typed business projections and a final, lossless legacy JSON presentation. */
public final class MongoCartReadAdapter implements CartReadPort {
    private final MongoTemplate mongo;
    private final CatalogSupport catalog;

    public MongoCartReadAdapter(MongoTemplate mongo, CatalogSupport catalog) {
        this.mongo = mongo;
        this.catalog = catalog;
    }

    private record LineSnapshot(
            String productId, String variantId, long quantity, Document original) implements Line {}

    private record CartSnapshot(String id, String addressId, Instant updatedAt, List<Line> items)
            implements Cart {}

    private record VariantSnapshot(
            String id,
            String sku,
            String color,
            String size,
            boolean active,
            long stock,
            Document original)
            implements Variant {}

    private record ProductSnapshot(
            String id,
            String shopId,
            String name,
            String imageUrl,
            long unitPrice,
            String status,
            String availability,
            List<Variant> variants,
            Document original)
            implements Product {}

    private record ShopSnapshot(
            String id,
            String name,
            String logoUrl,
            String status,
            boolean bankTransferAvailable,
            Document original)
            implements Shop {}

    private Document find(String collection, String field, Object value) {
        return mongo.findOne(
                Query.query(Criteria.where(field).is(value)), Document.class, collection);
    }

    private static Instant instant(Object value) {
        return value instanceof Date date ? date.toInstant() : null;
    }

    private static Document document(Map<String, Object> row) {
        return new Document(row);
    }

    private static String nullable(Document row, String field) {
        return row.get(field) == null ? null : str(row.get(field));
    }

    public Snapshot load(String userId, List<CartLine> override) {
        var saved = find("carts", "userId", userId);
        List<Line> lines =
                override == null
                        ? docs(saved == null ? null : saved.get("items")).stream()
                                .map(
                                        row ->
                                                (Line)
                                                        new LineSnapshot(
                                                                text(row, "productId"),
                                                                text(row, "variantId"),
                                                                number(row.get("quantity")),
                                                                document(row)))
                                .toList()
                        : override.stream()
                                .map(
                                        line ->
                                                (Line)
                                                        new LineSnapshot(
                                                                line.productId(),
                                                                line.variantId(),
                                                                line.quantity(),
                                                                new Document(
                                                                                "productId",
                                                                                line.productId())
                                                                        .append(
                                                                                "variantId",
                                                                                line.variantId())
                                                                        .append(
                                                                                "quantity",
                                                                                line.quantity())))
                                .toList();
        var cart =
                new CartSnapshot(
                        saved == null ? null : nullable(saved, "id"),
                        saved == null ? null : nullable(saved, "addressId"),
                        saved == null ? null : instant(saved.get("updatedAt")),
                        lines);
        var productIds = lines.stream().map(Line::productId).collect(Collectors.toSet());
        var storedProducts =
                productIds.isEmpty()
                        ? List.<Document>of()
                        : mongo.find(
                                Query.query(Criteria.where("id").in(productIds)),
                                Document.class,
                                "products");
        List<Product> products =
                storedProducts.stream()
                        .map(
                                row -> {
                                    List<Variant> variants =
                                            docs(row.get("variants")).stream()
                                                    .map(
                                                            variant ->
                                                                    (Variant)
                                                                            new VariantSnapshot(
                                                                                    text(
                                                                                            variant,
                                                                                            "id"),
                                                                                    text(
                                                                                            variant,
                                                                                            "sku"),
                                                                                    text(
                                                                                            variant,
                                                                                            "color"),
                                                                                    text(
                                                                                            variant,
                                                                                            "size"),
                                                                                    yes(
                                                                                            variant
                                                                                                    .get(
                                                                                                            "active")),
                                                                                    number(
                                                                                            variant
                                                                                                    .get(
                                                                                                            "stockQuantity")),
                                                                                    document(
                                                                                            variant)))
                                                    .toList();
                                    return (Product)
                                            new ProductSnapshot(
                                                    text(row, "id"),
                                                    text(row, "shopId"),
                                                    text(row, "name"),
                                                    text(row, "imageUrl"),
                                                    number(row.get("price")),
                                                    text(row, "status"),
                                                    text(row, "availability"),
                                                    variants,
                                                    row);
                                })
                        .toList();
        var shopIds = products.stream().map(Product::shopId).collect(Collectors.toSet());
        var storedShops =
                shopIds.isEmpty()
                        ? List.<Document>of()
                        : mongo.find(
                                Query.query(Criteria.where("id").in(shopIds)),
                                Document.class,
                                "shops");
        List<Shop> shops =
                storedShops.stream()
                        .map(
                                row -> {
                                    var payment = obj(row.get("paymentSettings"));
                                    boolean bank =
                                            yes(payment.get("bankTransferEnabled"))
                                                    && List.of(
                                                                    "bankName",
                                                                    "accountHolder",
                                                                    "accountNumber",
                                                                    "qrImageUrl")
                                                            .stream()
                                                            .allMatch(
                                                                    field ->
                                                                            !text(payment, field)
                                                                                    .isBlank());
                                    return (Shop)
                                            new ShopSnapshot(
                                                    text(row, "id"),
                                                    text(row, "name"),
                                                    str(row.getOrDefault("logoUrl", "")),
                                                    text(row, "status"),
                                                    bank,
                                                    row);
                                })
                        .toList();
        var eligible =
                catalog.eligibleShops().stream()
                        .map(shop -> text(shop, "id"))
                        .collect(Collectors.toSet());
        var user = find("users", "id", userId);
        boolean welcome = user != null && "available".equals(at(user, "welcomeOffer.status"));
        return new Snapshot(cart, products, shops, eligible, welcome);
    }

    public boolean ownsAddress(String userId, String addressId) {
        return mongo.exists(
                Query.query(Criteria.where("id").is(addressId).and("userId").is(userId)),
                "user_addresses");
    }

    public List<com.miroir.application.commerce.OrderItemSnapshot> checkoutItems(
            CartView.Group group) {
        return group.items().stream()
                .map(
                        item -> {
                            var product = ((ProductSnapshot) item.product()).original();
                            var variant = ((VariantSnapshot) item.variant()).original();
                            Object price = product.get("price");
                            return new com.miroir.application.commerce.OrderItemSnapshot(
                                    item.productId(),
                                    item.variantId(),
                                    nullable(product, "name"),
                                    nullable(product, "imageUrl"),
                                    nullable(variant, "sku"),
                                    nullable(variant, "color"),
                                    nullable(variant, "size"),
                                    price instanceof Number number
                                            ? number
                                            : price == null ? null : number(price),
                                    item.quantity(),
                                    item.lineTotal());
                        })
                .toList();
    }

    public List<com.miroir.application.commerce.OrderCostSnapshotPort.Line> costLines(
            CartView.Group group) {
        return group.items().stream()
                .map(
                        item ->
                                new com.miroir.application.commerce.OrderCostSnapshotPort.Line(
                                        item.variantId(),
                                        item.productId(),
                                        item.quantity(),
                                        ((VariantSnapshot) item.variant())
                                                .original()
                                                .get("costPrice")))
                .toList();
    }

    public Map<String, Object> presentation(CartView view, boolean includeCost) {
        var discount = view.discount();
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
        var groups =
                view.groups().stream()
                        .map(
                                group -> {
                                    var shop =
                                            group.shop() == null
                                                    ? null
                                                    : ((ShopSnapshot) group.shop()).original();
                                    var shopView =
                                            shop == null
                                                    ? null
                                                    : m(
                                                            "id",
                                                            shop.get("id"),
                                                            "name",
                                                            shop.get("name"),
                                                            "logoUrl",
                                                            shop.getOrDefault("logoUrl", ""),
                                                            "bankTransferAvailable",
                                                            group.shop().bankTransferAvailable());
                                    var items =
                                            group.items().stream()
                                                    .map(
                                                            item -> {
                                                                var out =
                                                                        copy(
                                                                                ((LineSnapshot)
                                                                                                item
                                                                                                        .source())
                                                                                        .original());
                                                                var product =
                                                                        item.product() == null
                                                                                ? null
                                                                                : ((ProductSnapshot)
                                                                                                item
                                                                                                        .product())
                                                                                        .original();
                                                                var variant =
                                                                        item.variant() == null
                                                                                ? null
                                                                                : copy(
                                                                                        ((VariantSnapshot)
                                                                                                        item
                                                                                                                .variant())
                                                                                                .original());
                                                                if (variant != null && !includeCost)
                                                                    variant.remove("costPrice");
                                                                out.putAll(
                                                                        m(
                                                                                "product",
                                                                                product == null
                                                                                        ? null
                                                                                        : pick(
                                                                                                product,
                                                                                                "id",
                                                                                                "name",
                                                                                                "imageUrl",
                                                                                                "price"),
                                                                                "variant",
                                                                                variant,
                                                                                "shopId",
                                                                                product == null
                                                                                        ? null
                                                                                        : product
                                                                                                .get(
                                                                                                        "shopId"),
                                                                                "available",
                                                                                item.available(),
                                                                                "issue",
                                                                                item.assessment()
                                                                                        .issue(),
                                                                                "lineTotal",
                                                                                item.lineTotal()));
                                                                return out;
                                                            })
                                                    .toList();
                                    return m(
                                            "shop",
                                            shopView,
                                            "items",
                                            items,
                                            "subtotal",
                                            group.subtotal(),
                                            "discountAmount",
                                            group.discountAmount(),
                                            "total",
                                            group.total());
                                })
                        .toList();
        return m(
                "id",
                view.source().id(),
                "addressId",
                view.source().addressId(),
                "groups",
                groups,
                "itemCount",
                view.itemCount(),
                "subtotal",
                view.subtotal(),
                "discount",
                welcome,
                "discountAmount",
                view.discountAmount(),
                "total",
                view.total(),
                "updatedAt",
                view.source().updatedAt() == null ? null : Date.from(view.source().updatedAt()));
    }
}
