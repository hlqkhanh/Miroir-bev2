package com.miroir.domain.catalog.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.*;

public final class Product {
    public enum Field {
        NAME,
        PRICE,
        STATUS,
        EMBEDDING_RESET
    }

    public record Edit(
            String name, ProductPrice price, String status, boolean embeddingContentChanged) {}

    private final String id, shopId;
    private final Instant createdAt, originalUpdatedAt;
    private final boolean isNew;
    private String name, status;
    private ProductPrice price;
    private Instant updatedAt;
    private final EnumSet<Field> changed = EnumSet.noneOf(Field.class);

    public Product(
            String id,
            String shopId,
            String name,
            ProductPrice price,
            String status,
            Instant createdAt,
            Instant updatedAt,
            boolean isNew) {
        this.id = id;
        this.shopId = shopId;
        this.name = name;
        this.price = price;
        this.status = status;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.originalUpdatedAt = updatedAt;
        this.isNew = isNew;
    }

    public static void validatePublication(String status, boolean shopActive) {
        require(
                !"published".equals(status) || shopActive,
                Kind.INVALID_INPUT,
                "Cannot publish a product for an inactive shop.");
    }

    public static Product create(
            String id,
            String shop,
            String name,
            ProductPrice price,
            String status,
            boolean shopActive,
            Instant now) {
        require(name != null && !name.isBlank(), Kind.INVALID_INPUT, "name is required.");
        require(price != null, Kind.INVALID_INPUT, "price is required.");
        require(
                !"published".equals(status) || shopActive,
                Kind.INVALID_INPUT,
                "Cannot publish a product for an inactive shop.");
        return new Product(id, shop, name, price, status, now, now, true);
    }

    public void edit(Edit edit, boolean shopActive, Instant now) {
        require(
                !"published".equals(edit.status()) || shopActive,
                Kind.INVALID_INPUT,
                "Cannot publish a product for an inactive shop.");
        if (edit.name() != null) {
            name = edit.name();
            changed.add(Field.NAME);
        }
        if (edit.price() != null) {
            price = edit.price();
            changed.add(Field.PRICE);
        }
        if (edit.status() != null) {
            status = edit.status();
            changed.add(Field.STATUS);
        }
        if (edit.embeddingContentChanged()) changed.add(Field.EMBEDDING_RESET);
        updatedAt = now;
    }

    public void changeStatus(String next, Instant now) {
        require(
                Set.of("draft", "published", "archived", "trashed").contains(next),
                Kind.INVALID_INPUT,
                "Invalid product status.");
        status = next;
        changed.add(Field.STATUS);
        updatedAt = now;
    }

    public void requireShop(String shop) {
        require(Objects.equals(shopId, shop), Kind.NOT_FOUND, "Product was not found.");
    }

    public String id() {
        return id;
    }

    public String shopId() {
        return shopId;
    }

    public String name() {
        return name;
    }

    public ProductPrice price() {
        return price;
    }

    public String status() {
        return status;
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public Instant originalUpdatedAt() {
        return originalUpdatedAt;
    }

    public boolean isNew() {
        return isNew;
    }

    public Set<Field> changes() {
        return Set.copyOf(changed);
    }
}
