package com.miroir.domain.commerce.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.time.Instant;
import java.util.*;

/** Aggregate root: owns the cart lines; callers cannot mutate its collection. */
public final class Cart {
    private final String id, userId;
    private final Instant createdAt;
    private final List<CartLine> lines;
    private String addressId;
    private Instant updatedAt;
    private boolean newCart;
    private boolean addressChanged;

    public Cart(
            String id,
            String userId,
            String addressId,
            List<CartLine> lines,
            Instant createdAt,
            Instant updatedAt,
            boolean newCart) {
        this.id = id;
        this.userId = userId;
        this.addressId = addressId;
        this.lines = new ArrayList<>(lines);
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.newCart = newCart;
    }

    public static Cart empty(String userId, Instant now) {
        return new Cart(UUID.randomUUID().toString(), userId, null, List.of(), now, now, true);
    }

    public void add(String product, String variant, long quantity, long available, Instant now) {
        require(quantity > 0, Kind.INVALID_INPUT, "quantity must be a positive integer.");
        CartLine current =
                lines.stream().filter(l -> l.matches(product, variant)).findFirst().orElse(null);
        long next;
        try {
            next = Math.addExact(quantity, current == null ? 0 : current.quantity());
        } catch (ArithmeticException e) {
            throw new com.miroir.domain.shared.DomainViolation(
                    Kind.CONFLICT, "Insufficient stock.");
        }
        require(next <= available, Kind.CONFLICT, "Insufficient stock.");
        if (current == null) lines.add(new CartLine(product, variant, next));
        else lines.set(lines.indexOf(current), new CartLine(product, variant, next));
        updatedAt = now;
    }

    public void change(String product, String variant, long quantity, long available, Instant now) {
        CartLine current = line(product, variant);
        require(quantity > 0, Kind.INVALID_INPUT, "quantity must be a positive integer.");
        require(quantity <= available, Kind.CONFLICT, "Insufficient stock.");
        lines.set(lines.indexOf(current), new CartLine(product, variant, quantity));
        updatedAt = now;
    }

    public void remove(String product, String variant, Instant now) {
        lines.remove(line(product, variant));
        updatedAt = now;
    }

    private CartLine line(String product, String variant) {
        return lines.stream()
                .filter(l -> l.matches(product, variant))
                .findFirst()
                .orElseThrow(
                        () ->
                                new com.miroir.domain.shared.DomainViolation(
                                        Kind.NOT_FOUND, "Cart item was not found."));
    }

    public void selectAddress(String address, Instant now) {
        addressId = address;
        addressChanged = true;
        updatedAt = now;
    }

    public void clear(Instant now) {
        lines.clear();
        updatedAt = now;
    }

    public boolean addressChanged() {
        return addressChanged;
    }

    public void persisted() {
        newCart = false;
    }

    public String id() {
        return id;
    }

    public String userId() {
        return userId;
    }

    public String addressId() {
        return addressId;
    }

    public List<CartLine> lines() {
        return List.copyOf(lines);
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant updatedAt() {
        return updatedAt;
    }

    public boolean isNew() {
        return newCart;
    }
}
