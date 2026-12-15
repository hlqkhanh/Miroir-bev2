package com.miroir.infrastructure.mongo.commerce;

import com.miroir.domain.commerce.model.Cart;
import com.miroir.domain.commerce.model.CartLine;
import com.miroir.domain.commerce.repository.CartRepository;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.util.*;

public final class MongoCartRepository implements CartRepository {
    private final MongoTemplate mongo;

    public MongoCartRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public Optional<Cart> findByUserId(String userId) {
        var stored =
                mongo.findOne(Query.query(Criteria.where("userId").is(userId)), CartDocument.class);
        if (stored == null) return Optional.empty();
        return Optional.of(
                new Cart(
                        stored.businessId() == null ? "" : stored.businessId(),
                        userId,
                        stored.addressId(),
                        stored.lines().stream()
                                .map(
                                        line ->
                                                new CartLine(
                                                        line.productId() == null
                                                                ? ""
                                                                : line.productId(),
                                                        line.variantId() == null
                                                                ? ""
                                                                : line.variantId(),
                                                        line.quantity() == null
                                                                ? 0
                                                                : line.quantity()))
                                .toList(),
                        stored.createdAt(),
                        stored.updatedAt(),
                        false));
    }

    public void save(Cart cart) {
        var query = Query.query(Criteria.where("userId").is(cart.userId()));
        var previous = mongo.findOne(query, Document.class, "carts");
        var original =
                previous == null
                        ? List.<Document>of()
                        : previous.getList("items", Document.class, List.of());
        // Known values come from the aggregate. Legacy extension fields survive in BSON only.
        var lines =
                cart.lines().stream()
                        .map(
                                line -> {
                                    var item =
                                            original.stream()
                                                    .filter(
                                                            before ->
                                                                    Objects.equals(
                                                                                    line
                                                                                            .productId(),
                                                                                    before.get(
                                                                                            "productId"))
                                                                            && Objects.equals(
                                                                                    line
                                                                                            .variantId(),
                                                                                    before.get(
                                                                                            "variantId")))
                                                    .findFirst()
                                                    .map(Document::new)
                                                    .orElseGet(Document::new);
                                    item.put("productId", line.productId());
                                    item.put("variantId", line.variantId());
                                    item.put("quantity", line.quantity());
                                    return item;
                                })
                        .toList();
        if (cart.isNew()) {
            var document = new Document();
            mongo.getConverter()
                    .write(
                            new CartDocument(
                                    null,
                                    cart.id(),
                                    cart.userId(),
                                    cart.addressId(),
                                    List.of(),
                                    cart.createdAt(),
                                    cart.updatedAt()),
                            document);
            document.put("items", lines);
            if (cart.addressChanged() || cart.addressId() != null)
                document.put("addressId", cart.addressId());
            mongo.insert(document, "carts");
            cart.persisted();
        } else {
            var update = new Update().set("items", lines).set("updatedAt", cart.updatedAt());
            if (cart.addressChanged()
                    || cart.addressId() != null
                    || previous != null && previous.containsKey("addressId"))
                update.set("addressId", cart.addressId());
            mongo.updateFirst(query, update, CartDocument.class);
        }
    }
}
